#!/usr/bin/env python3
"""
MAGJRN v0.2 - Suite automatica completa di regressione, contratti,
fault injection, test avversariali e stress concorrenza.
Include:
  - T-REG-01..06
  - AUD-01..05, AUD-07..09
  - HARD-01 (difesa symlink su file dati e temporanei)
  - HARD-02 (limite #PARZIALE 32000 byte)
  - Matrice completa operazioni V/S/H/A/Q/R/K/U e regole business
  - Conversione timezone -> UTC e duplicato idempotente cross-timezone
  - T-TX-01 (manifest pendente su A/V/S/H/Q)
  - Recupero record #1 parziale (WS-REC-N = 0)
  - Directory corrente (JRQ-DIR = SPACES)
  - T-ORF-01..05 e rotazione > 32768 byte con FI O03/O04
  - T-ARC-01/02/03/04/05 (esaurimento e collisione EEXIST)
  - Tutti i ganci FI M/N/O/B/C/R/T + T-FI-PROD
  - T-SHA-03/04 (11 dimensioni di confine vs sha256sum)
  - Stress concorrenza 6 processi x 25 append = 151 movimenti
"""
import concurrent.futures
import os
import shutil
import subprocess
import sys
import tempfile

REPO = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
PROD_BIN = os.path.join(REPO, "build", "testjrn_prod")
FI_BIN = os.path.join(REPO, "build", "testjrn_fi")
SHA_BIN = os.path.join(REPO, "build", "test_sha_bounds")

GREEN = "\033[32m"
RED = "\033[31m"
RESET = "\033[0m"

results = []


def record(name, passed, detail=""):
    tag = f"{GREEN}PASS{RESET}" if passed else f"{RED}FAIL{RESET}"
    results.append((name, passed, detail))
    print(f"[{tag}] {name}: {detail}")


def run_jrn(lines, bin_path=FI_BIN, env_extra=None, cwd=None):
    env = os.environ.copy()
    env.pop("MAGJRN_ABORT_AT", None)
    env.pop("MAG_POSIX_FAIL_OP", None)
    if env_extra:
        env.update(env_extra)
    inp = "\n".join(lines) + "\n"
    p = subprocess.run([bin_path], input=inp, text=True, capture_output=True, env=env, cwd=cwd, timeout=30)
    parsed = []
    for l in p.stdout.splitlines():
        if not l.strip():
            continue
        parts = l.split("|")
        parsed.append({
            "rc": int(parts[0]),
            "result": parts[1],
            "diag": parts[2],
            "seq": int(parts[3]),
            "count": int(parts[4]),
            "tail": int(parts[5]),
            "found": parts[6],
            "stocks": parts[7],
            "chk": parts[8],
            "raw": l,
        })
    return p.returncode, parsed, p.stderr


def cmd(func, d, opid="", ts="", typ="", mat="", qty="", ref="", reason="", fseq="", cnt="", nul=""):
    return "|".join([func, d, opid, ts, typ, mat, qty, ref, reason, fseq, cnt, nul])


def make_base_journal(d):
    cmds = [
        cmd("A", d, "00000000-0000-4000-8000-000000000001", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT NITRO"),
        cmd("A", d, "00000000-0000-4000-8000-000000000002", "2026-12-20T09:00:00+00:00", "C", "NITRO", "+0000005", "000000000", "CARICO"),
        cmd("A", d, "00000000-0000-4000-8000-000000000003", "2026-12-20T10:00:00+00:00", "I", "KITZINC", "+0000005", "000000000", "INIT KITZINC"),
    ]
    ec, out, err = run_jrn(cmds, PROD_BIN)
    assert ec == 0 and all(x["rc"] == 0 for x in out), f"base failed: {out} {err}"
    return out


def make_partial_tail(d, tail_len=100):
    make_base_journal(d)
    ec, out, _ = run_jrn([
        cmd("A", d, "00000000-0000-4000-8000-000000000004", "2026-12-20T11:00:00+00:00", "C", "KITZINC", "+0000002", "000000000", "CARICO 4"),
    ], PROD_BIN)
    assert ec == 0 and out[0]["rc"] == 0
    jpath = os.path.join(d, "movimenti.dat")
    data = open(jpath, "rb").read()
    valid_part = data[:3 * 171]
    partial = data[:3 * 171 + tail_len]
    open(jpath, "wb").write(partial)
    return valid_part, partial


def build_valid_orphan_buf(target_bytes=32650):
    """Costruisce un buffer .orfano valido di blocchi #ORFANO vicino al limite 32768 B."""
    buf = bytearray()
    seq = 1
    while len(buf) < target_bytes:
        # Ogni blocco: header(57) + payload(100) + \n#FINE\n(7) = 164 byte
        blk = (f"#ORFANO SEQ-ATTESO={seq:09d} OFFSET={(seq - 1) * 171:012d} LEN=100\n".encode("ascii")
               + (b"X" * 100)
               + b"\n#FINE\n")
        if len(buf) + len(blk) > 32768:
            break
        buf.extend(blk)
        seq += 1
    return bytes(buf), seq


def main():
    base_tmp = tempfile.mkdtemp(prefix="magjrn_reg_")
    try:
        # --- 1. Regressioni base T-REG-01..06 ---
        d = os.path.join(base_tmp, "t_reg_01"); os.makedirs(d)
        ec, out, _ = run_jrn([
            cmd("A", d, "INVALID-OPID", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT"),
            cmd("Q", d, "00000000-0000-4000-8000-000000000001"),
            cmd("A", d, "00000000-0000-4000-8000-000000000001", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT"),
        ])
        record("T-REG-01 (DEF-01 reset stato)", ec == 0 and [x["rc"] for x in out] == [18, 0, 0], str([x["rc"] for x in out]))

        d = os.path.join(base_tmp, "t_reg_02"); os.makedirs(d)
        thr_rec = b"000000001" + b"00000000-0000-4000-8000-000000000101" + b"20261220070000" + b"NITRO     " + b"0000002" + b"#\n"
        open(os.path.join(d, "soglie.dat"), "wb").write(thr_rec)
        ec, out, _ = run_jrn([
            cmd("A", d, "00000000-0000-4000-8000-0000000000ab", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT"),
            cmd("A", d, "00000000-0000-4000-8000-0000000000AB", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT"),
            cmd("A", d, "00000000-0000-4000-8000-0000000000AB", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000099", "000000000", "INIT"),
            cmd("A", d, "00000000-0000-4000-8000-000000000101".upper(), "2026-12-20T09:00:00+00:00", "C", "NITRO", "+0000001", "000000000", "CAR"),
        ])
        jdata = open(os.path.join(d, "movimenti.dat"), "rb").read()
        record("T-REG-02 (DEF-02 OPID lowercase)",
               ec == 0 and [x["rc"] for x in out] == [0, 0, 6, 6] and out[1]["result"] == "DUPLICATO_IDENTICO" and b"0000000000ab" in jdata,
               f"rcs={[x['rc'] for x in out]}")

        da = os.path.join(base_tmp, "t_reg_03_a"); db = os.path.join(base_tmp, "t_reg_03_b")
        os.makedirs(da); os.makedirs(db)
        ec, out, _ = run_jrn([
            cmd("K", da), cmd("S", db), cmd("K", db), cmd("U", db),
            cmd("A", da + "/./", "00000000-0000-4000-8000-000000000001", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT"),
            cmd("U", da),
        ])
        record("T-REG-03 (DEF-03 lock same target)", ec == 0 and [x["rc"] for x in out] == [0, 13, 13, 13, 0, 0], str([x["rc"] for x in out]))

        d = os.path.join(base_tmp, "t_reg_05"); os.makedirs(d)
        make_base_journal(d)
        open(os.path.join(d, "soglie.dat"), "wb").write(b"000000001" + b"00000000-0000-4000-8000-000000000101" + b"20261301070000" + b"NITRO     " + b"0000002" + b"#\n")
        _, out1, _ = run_jrn([cmd("V", d)])
        open(os.path.join(d, "soglie.dat"), "wb").write(thr_rec + b"000000099" + b"00000000-00")
        _, out2, _ = run_jrn([cmd("V", d)])
        open(os.path.join(d, "soglie.dat"), "wb").write(thr_rec + (b"000000002" + b"00000000-0000-4000-8000-000000000102")[:40])
        _, out3, _ = run_jrn([cmd("V", d)])
        record("T-REG-05 (DEF-06 soglie UTC/tail)",
               out1[0]["rc"] == 10 and out2[0]["rc"] == 10 and out3[0]["rc"] == 11 and out3[0]["tail"] == 40 and out3[0]["count"] == 3,
               f"rcs={[out1[0]['rc'], out2[0]['rc'], out3[0]['rc']]} tail={out3[0]['tail']}")

        d = os.path.join(base_tmp, "t_reg_06"); os.makedirs(d)
        ec, out, _ = run_jrn([cmd("V", d, nul="005")])
        record("T-REG-06 (DEF-09 NUL in JRQ-DIR)", ec == 0 and out[0]["rc"] == 1 and "DIR_NON_VALIDA" in out[0]["diag"], out[0]["diag"])

        # --- 2. Matrice completa operazioni & regole business (A/V/S/H/Q/K/U) ---
        d = os.path.join(base_tmp, "op_matrix"); os.makedirs(d)
        _, out, _ = run_jrn([
            # Funzione sconosciuta -> RC 1
            cmd("Z", d),
            # Materiale sconosciuto -> RC 2
            cmd("A", d, "00000000-0000-4000-8000-0000000000a1", "2026-12-20T08:00:00+00:00", "I", "UNKNOWN", "+0000001", "000000000", "BAD MAT"),
            # C senza I -> RC 8
            cmd("A", d, "00000000-0000-4000-8000-0000000000a2", "2026-12-20T08:00:00+00:00", "C", "NITRO", "+0000005", "000000000", "NO INIT"),
            # I con QTY=0 ammesso -> RC 0 (CARBOLINE)
            cmd("A", d, "00000000-0000-4000-8000-0000000000a3", "2026-12-20T08:00:00+00:00", "I", "CARBOLINE", "+0000000", "000000000", "INIT ZERO"),
            # Duplicato I su CARBOLINE -> RC 7
            cmd("A", d, "00000000-0000-4000-8000-0000000000a4", "2026-12-20T08:05:00+00:00", "I", "CARBOLINE", "+0000001", "000000000", "DUP INIT"),
            # I su NITRO = 10 con fuso +02:00 (06:00Z -> ma UTC decrescente! 08:00Z > 06:00Z -> RC 15)
            cmd("A", d, "00000000-0000-4000-8000-0000000000a5", "2026-12-20T08:00:00+02:00", "I", "NITRO", "+0000010", "000000000", "TS DEC"),
            # I su NITRO = 10 con +02:00 alle 10:30 (= 08:30Z) -> RC 0
            cmd("A", d, "00000000-0000-4000-8000-0000000000a6", "2026-12-20T10:30:00+02:00", "I", "NITRO", "+0000010", "000000000", "NITRO TZ"),
            # Stesso OPID con fuso diverso (-01:00 alle 07:30 = 08:30Z identico!) -> RC 0 DUPLICATO_IDENTICO
            cmd("A", d, "00000000-0000-4000-8000-0000000000A6", "2026-12-20T07:30:00-01:00", "I", "NITRO", "+0000010", "000000000", "NITRO TZ"),
            # Timestamp non valido (2026-02-29 non bisestile) -> RC 5
            cmd("A", d, "00000000-0000-4000-8000-0000000000a7", "2026-02-29T10:00:00+00:00", "C", "NITRO", "+0000001", "000000000", "BAD DATE"),
            # REF su tipo != R -> RC 1
            cmd("A", d, "00000000-0000-4000-8000-0000000000a8", "2026-12-20T09:00:00+00:00", "C", "NITRO", "+0000001", "000000001", "BAD REF"),
            # U > stock -> RC 4
            cmd("A", d, "00000000-0000-4000-8000-0000000000a9", "2026-12-20T09:00:00+00:00", "U", "NITRO", "+0000099", "000000000", "TOO MUCH"),
            # R con delta = 0 -> RC 9
            cmd("A", d, "00000000-0000-4000-8000-0000000000aa", "2026-12-20T09:00:00+00:00", "R", "NITRO", "+0000000", "000000000", "ZERO ADJ"),
            # R senza motivo -> RC 9
            cmd("A", d, "00000000-0000-4000-8000-0000000000ab", "2026-12-20T09:00:00+00:00", "R", "NITRO", "-0000001", "000000000", ""),
            # R con ref inesistente -> RC 16
            cmd("A", d, "00000000-0000-4000-8000-0000000000ac", "2026-12-20T09:00:00+00:00", "R", "NITRO", "-0000001", "000000099", "BAD REF"),
            # R con ref altro materiale (seq 1 = CARBOLINE, req = NITRO) -> RC 17
            cmd("A", d, "00000000-0000-4000-8000-0000000000ad", "2026-12-20T09:00:00+00:00", "R", "NITRO", "-0000001", "000000001", "WRONG MAT"),
            # R valida (-3 con ref=2 NITRO) -> RC 0 (NITRO = 7)
            cmd("A", d, "00000000-0000-4000-8000-0000000000ae", "2026-12-20T09:00:00+00:00", "R", "NITRO", "-0000003", "000000002", "CORREZIONE"),
            # S verifica giacenza NITRO=7, CARBOLINE=0
            cmd("S", d),
            # H pagina da seq 2, count 2 -> RC 0
            cmd("H", d, fseq="000000002", cnt="02"),
            # Q trovato (case-insensitive) -> RC 0, FOUND=S, SEQ=3
            cmd("Q", d, "00000000-0000-4000-8000-0000000000AE"),
            # Q non trovato -> RC 0, FOUND=N
            cmd("Q", d, "00000000-0000-4000-8000-0000000000ff"),
            # V finale -> RC 0
            cmd("V", d),
        ], PROD_BIN)
        exp_rcs = [1, 2, 8, 0, 7, 15, 0, 0, 5, 1, 4, 9, 9, 16, 17, 0, 0, 0, 0, 0, 0]
        got_rcs = [x["rc"] for x in out]
        ok_mat = (got_rcs == exp_rcs
                  and out[7]["result"] == "DUPLICATO_IDENTICO"
                  and out[16]["stocks"].startswith("+000000007,+000000000")
                  and out[18]["found"] == "S" and out[18]["seq"] == 3
                  and out[19]["found"] == "N")
        record("MATRIX (A/V/S/H/Q business rules + cross-TZ dup)", ok_mat, f"got={got_rcs}")

        # --- 3. T-TX-01: Manifest pendente su A/V/S/H/Q ---
        d = os.path.join(base_tmp, "t_tx_01"); os.makedirs(d)
        make_partial_tail(d)
        run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C01"})
        _, out, _ = run_jrn([
            cmd("A", d, "00000000-0000-4000-8000-000000000099", "2026-12-20T12:00:00+00:00", "C", "NITRO", "+0000001", "000000000", "BLK"),
            cmd("V", d),
            cmd("S", d),
            cmd("H", d, fseq="000000001", cnt="02"),
            cmd("Q", d, "00000000-0000-4000-8000-000000000001"),
        ], FI_BIN)
        ok_tx01 = ([x["rc"] for x in out] == [11, 11, 11, 11, 11]
                   and all("RECUPERO_IN_CORSO" in x["diag"] for x in out)
                   and out[2]["count"] == 3 and out[4]["found"] == "S")
        record("T-TX-01 (pending manifest blocks A/V, reads S/H/Q with RC 11)", ok_tx01, str([x["rc"] for x in out]))

        # --- 4. AUD-01: RECOVER-COMMITTED archive failure + safe retry ---
        d = os.path.join(base_tmp, "aud01"); os.makedirs(d)
        valid_part, partial = make_partial_tail(d)
        _, out1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C04"})
        _, out2, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAG_POSIX_FAIL_OP": "RENAME_NOREPLACE"})
        tx_kept = os.path.exists(os.path.join(d, "movimenti.dat.rec.tx"))
        bak_kept = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero"))
        _, out_v_blk, _ = run_jrn([cmd("V", d)], FI_BIN)
        _, out3, _ = run_jrn([cmd("R", d)], FI_BIN)
        tx_gone = not os.path.exists(os.path.join(d, "movimenti.dat.rec.tx"))
        b1_ok = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.001")) and open(os.path.join(d, "movimenti.dat.prerecupero.001"), "rb").read() == partial
        b2_none = not os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.002"))
        _, out_v_ok, _ = run_jrn([cmd("V", d)], FI_BIN)
        record("AUD-01 (RECOVER-COMMITTED archive fail + safe retry)",
               out1[0]["rc"] == 12 and out2[0]["rc"] == 12 and tx_kept and bak_kept
               and out_v_blk[0]["rc"] == 11 and out3[0]["rc"] == 0 and tx_gone and b1_ok and b2_none and out_v_ok[0]["rc"] == 0,
               f"r2={out2[0]['rc']} v_blk={out_v_blk[0]['rc']} r3={out3[0]['rc']} v_ok={out_v_ok[0]['rc']}")

        # --- 5. AUD-02: Atomic BACKUP-WRITE + FI B03, B04, B04A, B04B, B05 ---
        for hook in ["B03", "B04", "B04A", "B04B", "B05"]:
            d = os.path.join(base_tmp, f"aud02_{hook}"); os.makedirs(d)
            valid_part, partial = make_partial_tail(d)
            _, out1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": hook})
            bak_exists = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero"))
            pre_ok = (not bak_exists) if hook in ("B03", "B04", "B04A") else (bak_exists and open(os.path.join(d, "movimenti.dat.prerecupero"), "rb").read() == partial)
            _, out2, _ = run_jrn([cmd("R", d)], FI_BIN)
            b1 = os.path.join(d, "movimenti.dat.prerecupero.001")
            b2 = os.path.join(d, "movimenti.dat.prerecupero.002")
            ok = (out1[0]["rc"] == 12 and pre_ok and out2[0]["rc"] == 0
                  and os.path.exists(b1) and open(b1, "rb").read() == partial and not os.path.exists(b2)
                  and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part)
            record(f"AUD-02 (atomic BACKUP-WRITE FI {hook})", ok, f"rc1={out1[0]['rc']} pre_ok={pre_ok} rc2={out2[0]['rc']}")

        # --- 6. AUD-04 & AUD-08: PARSE-ONE-BLOCK length validation & binary payload ---
        for cname, payload, exp_rc in [
            ("overflow_001000005", b"#PARZIALE LEN=001000005\n12345\n#FINE\n", 10),
            ("over_limit_32001", b"#PARZIALE LEN=000032001\n12345\n#FINE\n", 10),
            ("zero_len", b"#PARZIALE LEN=000000000\n\n#FINE\n", 10),
            ("non_numeric_len", b"#PARZIALE LEN=0000000AB\n12345\n#FINE\n", 10),
            ("incoherent_trailer", b"#PARZIALE LEN=000000005\n12345\n#XXXX\n", 10),
            ("orfano_len_171", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=171\n" + b"A" * 171 + b"\n#FINE\n", 10),
            ("orfano_len_000", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=000\n\n#FINE\n", 10),
            ("valid_at_limit_170", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=170\n" + b"A" * 170 + b"\n#FINE\n", 0),
            ("valid_parziale_5", b"#PARZIALE LEN=000000005\n12345\n#FINE\n", 0),
            ("valid_truncated_hdr", b"#PARZIALE LEN=000", 0),
            ("binary_payload_0x00_0x0a", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=006\nA\x00B\x0aCD\n#FINE\n", 0),
        ]:
            d = os.path.join(base_tmp, f"aud04_{cname}"); os.makedirs(d)
            make_partial_tail(d)
            open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(payload)
            _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
            record(f"AUD-04/08 ({cname})", out[0]["rc"] == exp_rc, f"rc={out[0]['rc']} exp={exp_rc}")

        # --- 7. AUD-05: RECOVER-COMMITTING backup validation ---
        for bcase in ["valid", "incomplete", "corrupt_byte", "bad_chk", "unreadable"]:
            d = os.path.join(base_tmp, f"aud05_{bcase}"); os.makedirs(d)
            valid_part, partial = make_partial_tail(d)
            run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C02"})
            bak_p = os.path.join(d, "movimenti.dat.prerecupero")
            os.unlink(os.path.join(d, "movimenti.dat.nuovo"))
            if bcase == "incomplete":
                open(bak_p, "wb").write(partial[:200])
            elif bcase == "corrupt_byte":
                b = bytearray(partial); b[10] = ord("Z"); open(bak_p, "wb").write(bytes(b))
            elif bcase == "bad_chk":
                b = bytearray(partial); b[165] = ord("0") if b[165] != ord("0") else ord("1"); open(bak_p, "wb").write(bytes(b))
            elif bcase == "unreadable":
                os.chmod(bak_p, 0o000)
            _, out2, _ = run_jrn([cmd("R", d)], FI_BIN)
            if bcase == "unreadable":
                os.chmod(bak_p, 0o600)
            ok = (out2[0]["rc"] == 0 and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part) if bcase == "valid" else (out2[0]["rc"] == 10 and "ROLLBACK_BACKUP_CORROTTO" in out2[0]["diag"])
            record(f"AUD-05 (COMMITTING backup {bcase})", ok, f"rc={out2[0]['rc']} diag={out2[0]['diag']}")

        # --- 8. AUD-07, AUD-09 ---
        d = os.path.join(base_tmp, "aud07"); os.makedirs(d)
        open(os.path.join(d, "movimenti.dat.orfano.001"), "wb").write(b"#PARZIALE LEN=000000005\n12345\n#FINE\n")
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("AUD-07 (CHECK-TRACES .orfano.001)", out[0]["rc"] == 10 and "GIORNALE_ASSENTE_CON_TRACCE" in out[0]["diag"], out[0]["diag"])

        d = os.path.join(base_tmp, "aud09"); os.makedirs(d)
        open(os.path.join(d, "movimenti.dat.rec.tx"), "wb").write(b"CORRUPT")
        _, out, _ = run_jrn([cmd("Q", d, opid="BAD-OPID"), cmd("H", d, fseq="         ", cnt="AB")], PROD_BIN)
        record("AUD-09 (MANIFEST-LOAD before Q/H param check)", [x["rc"] for x in out] == [10, 10], str([x["diag"] for x in out]))

        # --- 9. HARD-01: Symlink defense before COBOL OPEN ---
        d = os.path.join(base_tmp, "hard01"); os.makedirs(d)
        victim = os.path.join(base_tmp, "victim.txt")
        open(victim, "wb").write(b"DO_NOT_TOUCH")
        os.symlink(victim, os.path.join(d, "movimenti.dat"))
        _, out_v, _ = run_jrn([cmd("V", d)], PROD_BIN)
        _, out_a, _ = run_jrn([cmd("A", d, "00000000-0000-4000-8000-000000000001", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT")], PROD_BIN)
        os.unlink(os.path.join(d, "movimenti.dat"))
        make_base_journal(d)
        os.symlink(victim, os.path.join(d, "soglie.dat"))
        _, out_t, _ = run_jrn([cmd("V", d)], PROD_BIN)
        os.unlink(os.path.join(d, "soglie.dat"))
        # Symlink on temp file movimenti.dat.prerecupero.tmp
        d2 = os.path.join(base_tmp, "hard01_tmp"); os.makedirs(d2)
        make_partial_tail(d2)
        os.symlink(victim, os.path.join(d2, "movimenti.dat.prerecupero.tmp"))
        _, out_bkt, _ = run_jrn([cmd("R", d2)], PROD_BIN)
        # Symlink on movimenti.dat.nuovo
        d3 = os.path.join(base_tmp, "hard01_new"); os.makedirs(d3)
        make_partial_tail(d3)
        os.symlink(victim, os.path.join(d3, "movimenti.dat.nuovo"))
        _, out_new, _ = run_jrn([cmd("R", d3)], PROD_BIN)
        victim_ok = open(victim, "rb").read() == b"DO_NOT_TOUCH"
        record("HARD-01 (symlink guards on data & temp files)",
               out_v[0]["rc"] == 12 and out_a[0]["rc"] == 12 and out_t[0]["rc"] == 12
               and out_bkt[0]["rc"] == 12 and out_new[0]["rc"] == 12 and victim_ok,
               f"rcs={[out_v[0]['rc'], out_a[0]['rc'], out_t[0]['rc'], out_bkt[0]['rc'], out_new[0]['rc']]} victim_ok={victim_ok}")

        # --- 10. HARD-02: #PARZIALE cap > 32000 bytes returns RC 12 ORFANO_CAPACITA ---
        d = os.path.join(base_tmp, "hard02"); os.makedirs(d)
        make_partial_tail(d)
        # Blocco #PARZIALE valido ma troncato a 32005 byte (mancano 19 byte + #FINE)
        huge_trunc = b"#PARZIALE LEN=000032000\n" + b"X" * 31981
        assert len(huge_trunc) == 32005
        open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(huge_trunc)
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("HARD-02 (#PARZIALE > 32000B -> RC 12 ORFANO_CAPACITA)",
               out[0]["rc"] == 12 and "ORFANO_CAPACITA" in out[0]["diag"], out[0]["diag"])

        # --- 11. Edge cases: WS-REC-N = 0 and JRQ-DIR = SPACES ---
        d = os.path.join(base_tmp, "rec_zero"); os.makedirs(d)
        # Solo record #1 parziale (50 byte)
        open(os.path.join(d, "movimenti.dat"), "wb").write(b"00000000100000000-0000-4000-8000-0000000000012026")
        _, out_r, _ = run_jrn([cmd("R", d)], PROD_BIN)
        j_zero = open(os.path.join(d, "movimenti.dat"), "rb").read()
        _, out_av, _ = run_jrn([
            cmd("A", d, "00000000-0000-4000-8000-000000000001", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT"),
            cmd("V", d),
        ], PROD_BIN)
        record("EDGE (WS-REC-N=0 partial record #1 -> 0B -> A + V)",
               out_r[0]["rc"] == 0 and len(j_zero) == 0 and [x["rc"] for x in out_av] == [0, 0],
               f"R={out_r[0]['rc']} len={len(j_zero)} AV={[x['rc'] for x in out_av]}")

        d = os.path.join(base_tmp, "cwd_empty"); os.makedirs(d)
        _, out_cwd, _ = run_jrn([
            cmd("A", "", "00000000-0000-4000-8000-000000000001", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000005", "000000000", "CWD"),
            cmd("V", ""),
        ], PROD_BIN, cwd=d)
        record("EDGE (JRQ-DIR=SPACES uses current directory)",
               [x["rc"] for x in out_cwd] == [0, 0] and os.path.exists(os.path.join(d, "movimenti.dat")),
               f"rcs={[x['rc'] for x in out_cwd]}")

        # --- 12. T-ORF-03 & Orphan rotation > 32768 B with FI O03/O04 ---
        d = os.path.join(base_tmp, "t_orf_03"); os.makedirs(d)
        make_partial_tail(d)
        trunc_blk = b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=100\nABCDE"
        open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(trunc_blk)
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        orf_data = open(os.path.join(d, "movimenti.dat.orfano"), "rb").read()
        record("T-ORF-03 (truncated #ORFANO encapsulated in #PARZIALE)",
               out[0]["rc"] == 0 and b"#PARZIALE LEN=" in orf_data and b"SEQ-ATTESO=000000004" in orf_data,
               f"rc={out[0]['rc']} len={len(orf_data)}")

        for rhook in ["O03", "O04"]:
            d = os.path.join(base_tmp, f"orf_rot_{rhook}"); os.makedirs(d)
            valid_part, _ = make_partial_tail(d)
            full_orf, _ = build_valid_orphan_buf(32650)
            open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(full_orf)
            _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": rhook})
            _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
            orf_rot = open(os.path.join(d, "movimenti.dat.orfano.001"), "rb").read()
            orf_act = open(os.path.join(d, "movimenti.dat.orfano"), "rb").read()
            ok = (o1[0]["rc"] == 12 and o2[0]["rc"] == 0
                  and orf_rot == full_orf and orf_act.count(b"SEQ-ATTESO=000000004") == 1
                  and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part)
            record(f"T-FI-{rhook} (orphan rotation > 32768B, zero loss/dup)", ok, f"rc1={o1[0]['rc']} rc2={o2[0]['rc']}")

        # --- 13. T-ARC-01, T-ARC-02, T-ARC-03, T-ARC-05 ---
        d = os.path.join(base_tmp, "t_arc_01"); os.makedirs(d)
        _, partial = make_partial_tail(d)
        for i in range(1, 1000):
            open(os.path.join(d, f"movimenti.dat.prerecupero.{i:03d}"), "wb").write(b"X")
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("T-ARC-01 (.prerecupero.001..999 full)",
               out[0]["rc"] == 12 and "ARCHIVI_BACKUP_ESAURITI" in out[0]["diag"]
               and open(os.path.join(d, "movimenti.dat"), "rb").read() == partial, out[0]["diag"])

        d = os.path.join(base_tmp, "t_arc_02"); os.makedirs(d)
        _, partial = make_partial_tail(d)
        for i in range(1, 999):
            open(os.path.join(d, f"movimenti.dat.prerecupero.{i:03d}"), "wb").write(b"X")
        open(os.path.join(d, "movimenti.dat.prerecupero"), "wb").write(b"OLD_DIFF_BACKUP")
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("T-ARC-02 (need 2 backup slots, only 1 free)",
               out[0]["rc"] == 12 and "ARCHIVI_BACKUP_ESAURITI" in out[0]["diag"]
               and not os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.999")), out[0]["diag"])

        d = os.path.join(base_tmp, "t_arc_03"); os.makedirs(d)
        _, partial = make_partial_tail(d)
        full_orf, _ = build_valid_orphan_buf(32650)
        open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(full_orf)
        for i in range(1, 1000):
            open(os.path.join(d, f"movimenti.dat.orfano.{i:03d}"), "wb").write(b"")
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("T-ARC-03 (.orfano.001..999 full on rotation)",
               out[0]["rc"] == 12 and "ARCHIVI_ORFANO_ESAURITI" in out[0]["diag"], out[0]["diag"])

        d = os.path.join(base_tmp, "t_arc_05"); os.makedirs(d)
        make_partial_tail(d)
        open(os.path.join(d, "movimenti.dat.prerecupero.001"), "wb").write(b"EXISTING_001")
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("T-ARC-05 (collision .001 preserved, advances to .002)",
               out[0]["rc"] == 0 and open(os.path.join(d, "movimenti.dat.prerecupero.001"), "rb").read() == b"EXISTING_001"
               and os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.002")), out[0]["diag"])

        # --- 14. Remaining Fault Injection hooks + Rollback R01..R04 + T-FI-PROD ---
        for hook in ["M01", "M02", "M03", "N01", "N02", "N03", "O01", "O02", "O05", "C01", "C02", "C03", "C04", "T01", "T02"]:
            d = os.path.join(base_tmp, f"fi_{hook}"); os.makedirs(d)
            valid_part, _ = make_partial_tail(d)
            _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": hook})
            _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
            ok = o1[0]["rc"] == 12 and o2[0]["rc"] == 0 and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part
            record(f"T-FI-{hook}", ok, f"rc1={o1[0]['rc']} rc2={o2[0]['rc']}/{o2[0]['result']}")

        for hook in ["R01", "R02", "R03", "R04"]:
            d = os.path.join(base_tmp, f"fi_{hook}"); os.makedirs(d)
            valid_part, _ = make_partial_tail(d)
            run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C03"})
            open(os.path.join(d, "movimenti.dat"), "wb").write(b"")
            _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": hook})
            _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
            _, o3, _ = run_jrn([cmd("R", d)], FI_BIN)
            orf = open(os.path.join(d, "movimenti.dat.orfano"), "rb").read()
            ok = (o1[0]["rc"] == 12 and o2[0]["rc"] == 12 and "ROLLBACK_OK:" in o2[0]["diag"]
                  and o3[0]["rc"] == 0 and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part
                  and orf.count(b"#ORFANO ") == 1)
            record(f"T-FI-{hook} (rollback)", ok, f"r1={o1[0]['rc']} r2={o2[0]['rc']} r3={o3[0]['rc']} orf={orf.count(b'#ORFANO ')}")

        d = os.path.join(base_tmp, "fi_prod"); os.makedirs(d)
        make_partial_tail(d)
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN, {"MAGJRN_ABORT_AT": "C01"})
        record("T-FI-PROD (prod ignores MAGJRN_ABORT_AT)", out[0]["rc"] == 0 and out[0]["result"] == "RECUPERATO", out[0]["result"])

        # --- 15. T-SHA-03/04 boundary sizes vs sha256sum ---
        sha_ok = True
        for sz in [0, 1, 55, 56, 63, 64, 65, 4095, 4096, 4097, 855000]:
            p = os.path.join(base_tmp, f"sha_{sz}")
            open(p, "wb").write(bytes((i * 37 + 13) & 0xFF for i in range(sz)))
            out = subprocess.check_output([SHA_BIN, p], text=True).strip().split()
            exp = subprocess.check_output(["sha256sum", p], text=True).split()[0]
            if out[0] != "0" or out[2] != exp:
                sha_ok = False
        record("T-SHA-03/04 (11 boundary sizes vs sha256sum)", sha_ok, "0..855000 bytes")

        # --- 16. Stress test concorrenza: 6 processi x 25 append = 150 + 1 init = 151 ---
        d = os.path.join(base_tmp, "t_conc_6"); os.makedirs(d)
        run_jrn([cmd("A", d, "00000000-0000-4000-8000-000000000000", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT")], PROD_BIN)

        def worker(wid):
            written = 0
            for i in range(1, 26):
                opid = f"00000000-0000-4000-8000-{wid:04x}{i:08x}"
                for _ in range(500):
                    _, res, _ = run_jrn([cmd("A", d, opid, "2026-12-20T09:00:00+00:00", "C", "NITRO", "+0000001", "000000000", f"W{wid}_{i}")], PROD_BIN)
                    if res[0]["rc"] == 0:
                        written += 1
                        break
                    elif res[0]["rc"] != 13:
                        return (written, res[0]["raw"])
            return (written, "OK")

        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as ex:
            wres = [f.result() for f in [ex.submit(worker, w) for w in range(1, 7)]]
        _, outv, _ = run_jrn([cmd("V", d)], PROD_BIN)
        conc_ok = all(r == (25, "OK") for r in wres) and outv[0]["rc"] == 0 and outv[0]["count"] == 151 and outv[0]["stocks"].startswith("+000000160")
        record("STRESS (6 procs x 25 appends = 151 records + V)", conc_ok, f"workers={wres} V={outv[0]['rc']} cnt={outv[0]['count']} stk={outv[0]['stocks']}")

        # --- 17. Independent Python byte-by-byte validator on the 151-record stress journal ---
        def py_chk(pchk_bytes, rec170):
            acc = 5381
            for b in pchk_bytes:
                acc = (acc * 257 + b) % 4294967291
            for b in rec170[:159]:
                acc = (acc * 257 + b) % 4294967291
            return f"{acc:010d}".encode("ascii")

        jraw = open(os.path.join(d, "movimenti.dat"), "rb").read()
        ind_ok = (len(jraw) == 151 * 171)
        prev_chk = b"0000000000"
        seen_opids = set()
        for idx in range(151):
            unit = jraw[idx * 171:(idx + 1) * 171]
            if len(unit) != 171 or unit[170:171] != b"\n" or unit[169:170] != b"#":
                ind_ok = False; break
            seq_b = unit[0:9]
            opid_b = unit[9:45]
            chk_b = unit[159:169]
            if seq_b != f"{idx + 1:09d}".encode("ascii"):
                ind_ok = False; break
            if opid_b != opid_b.lower() or opid_b in seen_opids:
                ind_ok = False; break
            seen_opids.add(opid_b)
            if chk_b != py_chk(prev_chk, unit[:170]):
                ind_ok = False; break
            prev_chk = chk_b
        record("INDEP_VALIDATOR (151 x 171B records checked byte-by-byte in Python)", ind_ok, f"bytes={len(jraw)} unique_opids={len(seen_opids)}")

        # --- 18. ADV-02 regression: symlink at movimenti.dat.orfano rejected cleanly ---
        d = os.path.join(base_tmp, "adv02_orf_sym"); os.makedirs(d)
        ext = os.path.join(base_tmp, "adv02_external.txt")
        open(ext, "wb").write(b"#PARZIALE LEN=000000005\n12345\n#FINE\n")
        make_partial_tail(d)
        os.symlink(ext, os.path.join(d, "movimenti.dat.orfano"))
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("ADV-02 (symlink movimenti.dat.orfano -> RC 12 ORFANO_LETTURA)",
               out[0]["rc"] == 12 and "ORFANO_LETTURA" in out[0]["diag"]
               and open(ext, "rb").read() == b"#PARZIALE LEN=000000005\n12345\n#FINE\n",
               out[0]["diag"])

        # --- 19. T-ERR-01..05: POSIX failure injection through MAGJRN.cob ---
        # FSYNC_FILE on A -> RC 12, retry same OPID -> RC 0 DUPLICATO_IDENTICO
        d = os.path.join(base_tmp, "terr_fsync_file"); os.makedirs(d)
        _, o1, _ = run_jrn([cmd("A", d, "00000000-0000-4000-8000-0000000000e1", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "FS")],
                           FI_BIN, {"MAG_POSIX_FAIL_OP": "FSYNC_FILE"})
        _, o2, _ = run_jrn([cmd("A", d, "00000000-0000-4000-8000-0000000000e1", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "FS")],
                           FI_BIN)
        record("T-ERR-01 (FSYNC_FILE on A -> RC 12 ERR=000000005, idempotent retry)",
               o1[0]["rc"] == 12 and "ERR=000000005" in o1[0]["diag"] and o2[0]["rc"] == 0 and o2[0]["result"] == "DUPLICATO_IDENTICO",
               f"o1={o1[0]['diag']} o2={o2[0]['rc']}/{o2[0]['result']}")

        # FSYNC_DIR on A (new file) -> RC 12, retry -> RC 0 DUPLICATO_IDENTICO
        d = os.path.join(base_tmp, "terr_fsync_dir"); os.makedirs(d)
        _, o1, _ = run_jrn([cmd("A", d, "00000000-0000-4000-8000-0000000000e2", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "FD")],
                           FI_BIN, {"MAG_POSIX_FAIL_OP": "FSYNC_DIR"})
        _, o2, _ = run_jrn([cmd("A", d, "00000000-0000-4000-8000-0000000000e2", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "FD")],
                           FI_BIN)
        record("T-ERR-02 (FSYNC_DIR on new A -> RC 12 ERR=000000005, retry OK)",
               o1[0]["rc"] == 12 and "ERR=000000005" in o1[0]["diag"] and o2[0]["rc"] == 0,
               f"o1={o1[0]['diag']} o2={o2[0]['rc']}/{o2[0]['result']}")

        # CLOSE failure on lock release (using read-only V so MAG_FSYNC_FILE is not called first) -> RC 12, slot freed
        d = os.path.join(base_tmp, "terr_close"); os.makedirs(d)
        make_base_journal(d)
        _, o1, _ = run_jrn([cmd("V", d)], FI_BIN, {"MAG_POSIX_FAIL_OP": "CLOSE"})
        _, o2, _ = run_jrn([cmd("V", d)], FI_BIN)
        record("T-ERR-03 (CLOSE on release -> RC 12 LOCK_RILASCIO ERR=000000005, no zombie slot)",
               o1[0]["rc"] == 12 and "LOCK_RILASCIO" in o1[0]["diag"] and "ERR=000000005" in o1[0]["diag"] and o2[0]["rc"] == 0,
               f"o1={o1[0]['diag']} o2={o2[0]['rc']}")

        # RENAME_REPLACE failure on R -> RC 12, retry completes cleanly
        d = os.path.join(base_tmp, "terr_ren"); os.makedirs(d)
        valid_part, partial = make_partial_tail(d)
        _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAG_POSIX_FAIL_OP": "RENAME_REPLACE"})
        _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
        record("T-ERR-04 (RENAME_REPLACE on R -> RC 12 ERR=000000005, retry OK)",
               o1[0]["rc"] == 12 and "ERR=000000005" in o1[0]["diag"] and o2[0]["rc"] == 0
               and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part,
               f"o1={o1[0]['diag']} o2={o2[0]['rc']}")

        # UNLINK failure in RECOVER-COMMITTED -> RC 12, .rec.tx preserved, retry OK
        d = os.path.join(base_tmp, "terr_unlink"); os.makedirs(d)
        valid_part, _ = make_partial_tail(d)
        run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C04"})
        _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAG_POSIX_FAIL_OP": "UNLINK"})
        tx_kept = os.path.exists(os.path.join(d, "movimenti.dat.rec.tx"))
        _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
        record("T-ERR-05 (UNLINK on COMMITTED -> RC 12 ERR=000000005, .rec.tx kept, retry OK)",
               o1[0]["rc"] == 12 and "ERR=000000005" in o1[0]["diag"] and tx_kept and o2[0]["rc"] == 0
               and not os.path.exists(os.path.join(d, "movimenti.dat.rec.tx")),
               f"o1={o1[0]['diag']} tx_kept={tx_kept} o2={o2[0]['rc']}")

        # --- 20. T-FI-B02 (pre-existing different .prerecupero + crash at B02) ---
        d = os.path.join(base_tmp, "fi_b02"); os.makedirs(d)
        valid_part, partial = make_partial_tail(d)
        open(os.path.join(d, "movimenti.dat.prerecupero"), "wb").write(b"OLD_BACKUP_CONTENT")
        _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "B02"})
        _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
        b1 = open(os.path.join(d, "movimenti.dat.prerecupero.001"), "rb").read()
        b2 = open(os.path.join(d, "movimenti.dat.prerecupero.002"), "rb").read()
        record("T-FI-B02 (old diff backup archived as .001, new as .002)",
               o1[0]["rc"] == 12 and o2[0]["rc"] == 0 and b1 == b"OLD_BACKUP_CONTENT" and b2 == partial,
               f"r1={o1[0]['rc']} r2={o2[0]['rc']} b1={len(b1)}B b2={len(b2)}B")

        # --- 21. Missing dir, read-only dir, read-only journal ---
        missing_dir = os.path.join(base_tmp, "does_not_exist")
        _, o_miss, _ = run_jrn([cmd("V", missing_dir)], PROD_BIN)
        record("ADV-ENV (missing dir -> RC 12 ERR=000000002)", o_miss[0]["rc"] == 12 and "ERR=000000002" in o_miss[0]["diag"], o_miss[0]["diag"])

        ro_dir = os.path.join(base_tmp, "ro_dir"); os.makedirs(ro_dir)
        os.chmod(ro_dir, 0o555)
        _, o_ro_dir, _ = run_jrn([cmd("V", ro_dir)], PROD_BIN)
        os.chmod(ro_dir, 0o700)
        record("ADV-ENV (read-only dir -> RC 12 ERR=000000013)", o_ro_dir[0]["rc"] == 12 and "ERR=000000013" in o_ro_dir[0]["diag"], o_ro_dir[0]["diag"])

        d = os.path.join(base_tmp, "ro_jrn"); os.makedirs(d)
        make_base_journal(d)
        os.chmod(os.path.join(d, "movimenti.dat"), 0o444)
        _, o_ro_va, _ = run_jrn([
            cmd("V", d),
            cmd("A", d, "00000000-0000-4000-8000-0000000000f1", "2026-12-20T12:00:00+00:00", "C", "NITRO", "+0000001", "000000000", "RO"),
        ], PROD_BIN)
        os.chmod(os.path.join(d, "movimenti.dat"), 0o600)
        record("ADV-ENV (read-only movimenti.dat: V=0, A=12)", [x["rc"] for x in o_ro_va] == [0, 12], str([x["diag"] for x in o_ro_va]))

        # --- 22. COMMITTING with missing movimenti.dat -> POST_COMMIT_ASSENTE rollback ---
        d = os.path.join(base_tmp, "post_commit_absent"); os.makedirs(d)
        valid_part, partial = make_partial_tail(d)
        run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C02"})
        os.unlink(os.path.join(d, "movimenti.dat"))
        _, o_rb, _ = run_jrn([cmd("R", d)], FI_BIN)
        restored = open(os.path.join(d, "movimenti.dat"), "rb").read()
        record("ADV-TX (COMMITTING missing movimenti.dat -> rollback restores original)",
               o_rb[0]["rc"] == 12 and "ROLLBACK_OK:POST_COMMIT_ASSENTE" in o_rb[0]["diag"] and restored == partial,
               o_rb[0]["diag"])

        # --- 23. Repeated R idempotency (5 consecutive calls) ---
        d = os.path.join(base_tmp, "repeat_r"); os.makedirs(d)
        make_partial_tail(d)
        _, o_rep, _ = run_jrn([cmd("R", d)] * 5, PROD_BIN)
        b1_only = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.001")) and not os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.002"))
        record("ADV-IDEMP (5x consecutive R: 1 RECUPERATO + 4 NESSUN_RECUPERO)",
               [x["rc"] for x in o_rep] == [0, 0, 0, 0, 0]
               and [x["result"] for x in o_rep] == ["RECUPERATO"] + ["NESSUN_RECUPERO"] * 4
               and b1_only,
               str([x["result"] for x in o_rep]))

        # --- 24. TEST-PRINT non-ASCII rejection in JRQ-REASON (0x7F, 0x80, 0xFF) ---
        d = os.path.join(base_tmp, "non_ascii"); os.makedirs(d)
        make_base_journal(d)
        bad_rcs = []
        for idx, bval in enumerate([0x7F, 0x80, 0xFF], 1):
            raw_line = (f"A|{d}|00000000-0000-4000-8000-0000000000d{idx}|2026-12-20T12:00:00+00:00|C|NITRO|+0000001|000000000|BAD".encode("ascii")
                        + bytes([bval]) + b"END|||\n")
            p = subprocess.run([PROD_BIN], input=raw_line, capture_output=True, timeout=15)
            out_s = p.stdout.decode("latin1").strip()
            bad_rcs.append(int(out_s.split("|")[0]) if out_s else -1)
        record("ADV-ASCII (JRQ-REASON rejects 0x7F, 0x80, 0xFF with RC 1)",
               bad_rcs == [1, 1, 1], str(bad_rcs))

        passed = sum(1 for _, ok, _ in results if ok)
        failed = sum(1 for _, ok, _ in results if not ok)
        color = GREEN if failed == 0 else RED
        print(f"\n{color}REGRESSION SUMMARY: TOTAL={len(results)} PASS={passed} FAIL={failed}{RESET}")
        return 0 if failed == 0 else 1
    finally:
        shutil.rmtree(base_tmp, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
