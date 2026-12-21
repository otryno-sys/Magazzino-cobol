#!/usr/bin/env python3
"""
MAGJRN v0.2 - Suite automatica di regressione, fault injection e concorrenza.
Include tutti i test di verifica per AUD-01..AUD-05 e i rilievi collegati.
"""
import concurrent.futures
import hashlib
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


def run_jrn(lines, bin_path=FI_BIN, env_extra=None):
    env = os.environ.copy()
    env.pop("MAGJRN_ABORT_AT", None)
    env.pop("MAG_POSIX_FAIL_OP", None)
    if env_extra:
        env.update(env_extra)
    inp = "\n".join(lines) + "\n"
    p = subprocess.run([bin_path], input=inp, text=True, capture_output=True, env=env, timeout=30)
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


def tx_checksum(buf405):
    acc = 5381
    for b in buf405:
        acc = (acc * 257 + b) % 4294967291
    return f"{acc:010d}".encode("ascii")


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

        # --- 2. AUD-01: RECOVER-COMMITTED archive failure + safe retry ---
        d = os.path.join(base_tmp, "aud01"); os.makedirs(d)
        valid_part, partial = make_partial_tail(d)
        _, out1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C04"})
        _, out2, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAG_POSIX_FAIL_OP": "RENAME_NOREPLACE"})
        tx_kept = os.path.exists(os.path.join(d, "movimenti.dat.rec.tx"))
        bak_kept = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero"))
        _, out_v_blocked, _ = run_jrn([cmd("V", d)], FI_BIN)
        # Retry sicuro senza errore -> deve completare, archiviare in .001, rimuovere .rec.tx
        _, out3, _ = run_jrn([cmd("R", d)], FI_BIN)
        tx_gone = not os.path.exists(os.path.join(d, "movimenti.dat.rec.tx"))
        b1_ok = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.001")) and open(os.path.join(d, "movimenti.dat.prerecupero.001"), "rb").read() == partial
        b2_none = not os.path.exists(os.path.join(d, "movimenti.dat.prerecupero.002"))
        _, out_v_ok, _ = run_jrn([cmd("V", d)], FI_BIN)
        ok_aud01 = (out1[0]["rc"] == 12 and out2[0]["rc"] == 12 and out2[0]["result"] == "ERRORE"
                    and tx_kept and bak_kept and out_v_blocked[0]["rc"] == 11
                    and out3[0]["rc"] == 0 and out3[0]["result"] == "RECUPERATO"
                    and tx_gone and b1_ok and b2_none and out_v_ok[0]["rc"] == 0)
        record("AUD-01 (RECOVER-COMMITTED archive fail + safe retry)", ok_aud01,
               f"r2={out2[0]['rc']}/{out2[0]['result']} tx_kept={tx_kept} v_blk={out_v_blocked[0]['rc']} r3={out3[0]['rc']}/{out3[0]['result']} v_ok={out_v_ok[0]['rc']}")

        # --- 3. AUD-02: Atomic BACKUP-WRITE + fault injection B03, B04, B04A, B04B, B05 ---
        for hook in ["B03", "B04", "B04A", "B04B", "B05"]:
            d = os.path.join(base_tmp, f"aud02_{hook}"); os.makedirs(d)
            valid_part, partial = make_partial_tail(d)
            _, out1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": hook})
            bak_exists_after_crash = os.path.exists(os.path.join(d, "movimenti.dat.prerecupero"))
            if hook in ("B03", "B04", "B04A"):
                pre_ok = not bak_exists_after_crash
            else:
                pre_ok = bak_exists_after_crash and open(os.path.join(d, "movimenti.dat.prerecupero"), "rb").read() == partial
            _, out2, _ = run_jrn([cmd("R", d)], FI_BIN)
            b1 = os.path.join(d, "movimenti.dat.prerecupero.001")
            b2 = os.path.join(d, "movimenti.dat.prerecupero.002")
            bkt = os.path.join(d, "movimenti.dat.prerecupero.tmp")
            ok = (out1[0]["rc"] == 12 and pre_ok and out2[0]["rc"] == 0 and out2[0]["result"] == "RECUPERATO"
                  and os.path.exists(b1) and open(b1, "rb").read() == partial
                  and not os.path.exists(b2) and not os.path.exists(bkt)
                  and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part)
            record(f"AUD-02 (atomic BACKUP-WRITE FI {hook})", ok,
                   f"rc1={out1[0]['rc']} pre_ok={pre_ok} rc2={out2[0]['rc']} b1_exact={os.path.exists(b1) and os.path.getsize(b1)==len(partial)} no_b2={not os.path.exists(b2)}")

        # --- 4. AUD-04: PARSE-ONE-BLOCK length validation ---
        aud04_cases = [
            ("overflow_001000005", b"#PARZIALE LEN=001000005\n12345\n#FINE\n", 10),
            ("over_limit_32001", b"#PARZIALE LEN=000032001\n12345\n#FINE\n", 10),
            ("zero_len", b"#PARZIALE LEN=000000000\n\n#FINE\n", 10),
            ("non_numeric_len", b"#PARZIALE LEN=0000000AB\n12345\n#FINE\n", 10),
            ("incoherent_trailer", b"#PARZIALE LEN=000000005\n12345\n#XXXX\n", 10),
            ("orfano_len_171", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=171\n" + b"A" * 171 + b"\n#FINE\n", 10),
            ("orfano_len_000", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=000\n\n#FINE\n", 10),
            ("valid_at_limit_170", b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=170\n" + b"A" * 170 + b"\n#FINE\n", 0),
            ("valid_parziale_5", b"#PARZIALE LEN=000000005\n12345\n#FINE\n", 0),
            ("valid_truncated_hdr", b"#PARZIALE LEN=000", 0),  # active .orfano encapsulates truncated tail in #PARZIALE
        ]
        for cname, payload, exp_rc in aud04_cases:
            d = os.path.join(base_tmp, f"aud04_{cname}"); os.makedirs(d)
            make_partial_tail(d)
            open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(payload)
            _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
            record(f"AUD-04 ({cname})", out[0]["rc"] == exp_rc, f"rc={out[0]['rc']} exp={exp_rc} diag={out[0]['diag']}")

        # --- 5. AUD-05: RECOVER-COMMITTING backup validation (valid, incomplete, corrupt, bad chk, unreadable) ---
        for bcase in ["valid", "incomplete", "corrupt_byte", "bad_chk", "unreadable"]:
            d = os.path.join(base_tmp, f"aud05_{bcase}"); os.makedirs(d)
            valid_part, partial = make_partial_tail(d)
            # Stop at C02 (TX=COMMITTING, before rename, .prerecupero and .nuovo present)
            _, out1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": "C02"})
            assert out1[0]["rc"] == 12
            bak_p = os.path.join(d, "movimenti.dat.prerecupero")
            new_p = os.path.join(d, "movimenti.dat.nuovo")
            # Remove .nuovo so RECOVER-COMMITTING must regenerate from .prerecupero via SCAN-ALT
            os.unlink(new_p)
            if bcase == "incomplete":
                open(bak_p, "wb").write(partial[:200])
            elif bcase == "corrupt_byte":
                b = bytearray(partial); b[10] = ord('Z')
                open(bak_p, "wb").write(bytes(b))
            elif bcase == "bad_chk":
                b = bytearray(partial); b[165] = ord('0') if b[165] != ord('0') else ord('1')
                open(bak_p, "wb").write(bytes(b))
            elif bcase == "unreadable":
                os.chmod(bak_p, 0o000)
            _, out2, _ = run_jrn([cmd("R", d)], FI_BIN)
            if bcase == "unreadable":
                os.chmod(bak_p, 0o600)
            if bcase == "valid":
                ok = out2[0]["rc"] == 0 and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part
            else:
                ok = out2[0]["rc"] == 10 and "ROLLBACK_BACKUP_CORROTTO" in out2[0]["diag"]
            record(f"AUD-05 (COMMITTING backup {bcase})", ok, f"rc={out2[0]['rc']} diag={out2[0]['diag']}")

        # --- 6. AUD-07, AUD-08, AUD-09 ---
        # AUD-07: absent journal with .orfano.001 -> RC 10 GIORNALE_ASSENTE_CON_TRACCE
        d = os.path.join(base_tmp, "aud07"); os.makedirs(d)
        open(os.path.join(d, "movimenti.dat.orfano.001"), "wb").write(b"#PARZIALE LEN=000000005\n12345\n#FINE\n")
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("AUD-07 (CHECK-TRACES .orfano.001)", out[0]["rc"] == 10 and "GIORNALE_ASSENTE_CON_TRACCE" in out[0]["diag"], out[0]["diag"])

        # AUD-08: binary bytes (0x0A, 0x00) in #ORFANO block accepted by PARSE-ONE-BLOCK
        d = os.path.join(base_tmp, "aud08"); os.makedirs(d)
        make_partial_tail(d)
        bin_orf = b"#ORFANO SEQ-ATTESO=000000001 OFFSET=000000000000 LEN=006\nA\x00B\x0aCD\n#FINE\n"
        open(os.path.join(d, "movimenti.dat.orfano"), "wb").write(bin_orf)
        _, out, _ = run_jrn([cmd("R", d)], PROD_BIN)
        record("AUD-08 (binary payload in #ORFANO)", out[0]["rc"] == 0 and out[0]["result"] == "RECUPERATO", out[0]["raw"])

        # AUD-09: corrupt manifest takes precedence over invalid params in H and Q
        d = os.path.join(base_tmp, "aud09"); os.makedirs(d)
        open(os.path.join(d, "movimenti.dat.rec.tx"), "wb").write(b"CORRUPT")
        _, out, _ = run_jrn([cmd("Q", d, opid="BAD-OPID")], PROD_BIN)
        record("AUD-09 (MANIFEST-LOAD before Q param check)", out[0]["rc"] == 10 and "MANIFEST_CORROTTO" in out[0]["diag"], out[0]["diag"])

        # --- 7. Remaining Fault Injection hooks + Rollback R01..R04 + T-FI-PROD ---
        for hook in ["M01", "M02", "M03", "N01", "N02", "N03", "O01", "O02", "O05", "C01", "C02", "C03", "C04", "T01", "T02"]:
            d = os.path.join(base_tmp, f"fi_{hook}"); os.makedirs(d)
            valid_part, partial = make_partial_tail(d)
            _, o1, _ = run_jrn([cmd("R", d)], FI_BIN, {"MAGJRN_ABORT_AT": hook})
            _, o2, _ = run_jrn([cmd("R", d)], FI_BIN)
            ok = o1[0]["rc"] == 12 and o2[0]["rc"] == 0 and open(os.path.join(d, "movimenti.dat"), "rb").read() == valid_part
            record(f"T-FI-{hook}", ok, f"rc1={o1[0]['rc']} rc2={o2[0]['rc']}/{o2[0]['result']}")

        for hook in ["R01", "R02", "R03", "R04"]:
            d = os.path.join(base_tmp, f"fi_{hook}"); os.makedirs(d)
            valid_part, partial = make_partial_tail(d)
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

        # --- 8. T-SHA-03/04 boundary sizes vs sha256sum ---
        sha_ok = True
        for sz in [0, 1, 55, 56, 63, 64, 65, 4095, 4096, 4097, 855000]:
            p = os.path.join(base_tmp, f"sha_{sz}")
            open(p, "wb").write(bytes((i * 37 + 13) & 0xFF for i in range(sz)))
            out = subprocess.check_output([SHA_BIN, p], text=True).strip().split()
            exp = subprocess.check_output(["sha256sum", p], text=True).split()[0]
            if out[0] != "0" or out[2] != exp:
                sha_ok = False
        record("T-SHA-03/04 (11 boundary sizes vs sha256sum)", sha_ok, "0..855000 bytes")

        # --- 9. T-CONC: 4 concurrent processes x 25 appends = 100 + 1 init = 101 ---
        d = os.path.join(base_tmp, "t_conc"); os.makedirs(d)
        run_jrn([cmd("A", d, "00000000-0000-4000-8000-000000000000", "2026-12-20T08:00:00+00:00", "I", "NITRO", "+0000010", "000000000", "INIT")], PROD_BIN)

        def worker(wid):
            written = 0
            for i in range(1, 26):
                opid = f"00000000-0000-4000-8000-{wid:04x}{i:08x}"
                for _ in range(300):
                    _, res, _ = run_jrn([cmd("A", d, opid, "2026-12-20T09:00:00+00:00", "C", "NITRO", "+0000001", "000000000", f"W{wid}_{i}")], PROD_BIN)
                    if res[0]["rc"] == 0:
                        written += 1
                        break
                    elif res[0]["rc"] != 13:
                        return (written, res[0]["raw"])
            return (written, "OK")

        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex:
            wres = [f.result() for f in [ex.submit(worker, w) for w in range(1, 5)]]
        _, outv, _ = run_jrn([cmd("V", d)], PROD_BIN)
        conc_ok = all(r == (25, "OK") for r in wres) and outv[0]["rc"] == 0 and outv[0]["count"] == 101 and outv[0]["stocks"].startswith("+000000110")
        record("T-CONC (4 procs x 25 appends = 101 records + V)", conc_ok, f"workers={wres} V={outv[0]['rc']} cnt={outv[0]['count']} stk={outv[0]['stocks']}")

        passed = sum(1 for _, ok, _ in results if ok)
        failed = sum(1 for _, ok, _ in results if not ok)
        color = GREEN if failed == 0 else RED
        print(f"\n{color}REGRESSION SUMMARY: TOTAL={len(results)} PASS={passed} FAIL={failed}{RESET}")
        return 0 if failed == 0 else 1
    finally:
        shutil.rmtree(base_tmp, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
