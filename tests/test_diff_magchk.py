#!/usr/bin/env python3
"""
Test differenziale indipendente per MAGCHK.
Oracolo Python puro scritto dalla specifica (seed=5381, mult=257, mod=4294967291),
non derivato dal sorgente COBOL.
"""
import os
import random
import subprocess
import sys

REPO = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
HARNESS = os.path.join(REPO, "build", "harness_magchk")

GREEN = "\033[32m"
RED = "\033[31m"
RESET = "\033[0m"


def oracle_chk(pchk_bytes: bytes, rec170: bytes) -> int:
    acc = 5381
    for b in pchk_bytes:
        acc = (acc * 257 + b) % 4294967291
    for b in rec170[:159]:
        acc = (acc * 257 + b) % 4294967291
    return acc


def call_batch(items):
    inp = "\n".join(f"{fn}|{pchk}|{rec.hex()}" for fn, pchk, rec in items) + "\n"
    p = subprocess.run([HARNESS], input=inp, text=True, capture_output=True, check=True, timeout=30)
    out = []
    for line in p.stdout.splitlines():
        if line.strip():
            rc_s, chk_s = line.split("|")
            out.append((int(rc_s), int(chk_s)))
    assert len(out) == len(items), f"len mismatch: {len(out)} vs {len(items)}"
    return out


def make_rec(payload: bytes, chk: int, end: bytes = b"#") -> bytes:
    assert len(payload) == 159
    return payload + f"{chk:010d}".encode("ascii") + end


def main():
    rng = random.Random(20261221)
    cases = []  # (label, fn, pchk_str, rec170, exp_rc, exp_out)

    # 1. All 256 byte values 0x00..0xFF (2 records covering 0..158 and 159..255)
    p1 = bytes(range(159))
    c1 = oracle_chk(b"0000000000", p1)
    cases.append(("bytes_0_158_C", "C", "0000000000", make_rec(p1, 0), 0, c1))
    cases.append(("bytes_0_158_V", "V", "0000000000", make_rec(p1, c1), 0, c1))

    p2 = bytes(range(159, 256)) + b"\x00" * (159 - 97)
    c2 = oracle_chk(f"{c1:010d}".encode("ascii"), p2)
    cases.append(("bytes_159_255_C", "C", f"{c1:010d}", make_rec(p2, 0), 0, c2))
    cases.append(("bytes_159_255_V", "V", f"{c1:010d}", make_rec(p2, c2), 0, c2))

    # 2. Overflow boundaries (max prev chk and all 0xFF bytes)
    p_ff = b"\xFF" * 159
    for pchk in ["4294967290", "9999999999", "0000000000"]:
        ce = oracle_chk(pchk.encode("ascii"), p_ff)
        cases.append((f"overflow_{pchk}", "C", pchk, make_rec(p_ff, 0), 0, ce))
        cases.append((f"overflow_V_{pchk}", "V", pchk, make_rec(p_ff, ce), 0, ce))

    # 3. 200 deterministic pseudo-random records (compute + verify)
    for i in range(200):
        pchk = f"{rng.randint(0, 4294967290):010d}"
        payload = bytes(rng.randint(0, 255) for _ in range(159))
        ce = oracle_chk(pchk.encode("ascii"), payload)
        cases.append((f"rand_C_{i}", "C", pchk, make_rec(payload, 0), 0, ce))
        cases.append((f"rand_V_{i}", "V", pchk, make_rec(payload, ce), 0, ce))

    # 4. Chained 20-record sequence
    prev = 0
    for i in range(20):
        pchk = f"{prev:010d}"
        payload = f"{i+1:09d}CHAIN_TEST_{i:02d}".ljust(159, " ").encode("ascii")
        ce = oracle_chk(pchk.encode("ascii"), payload)
        cases.append((f"chain_{i}", "V", pchk, make_rec(payload, ce), 0, ce))
        prev = ce

    # 5. Single-byte tamper at every field boundary
    base_p = b"00000000100000000-0000-4000-8000-00000000000120261221100000+0000INITRO     0000010+0000010000000000" + b"M".ljust(60, b" ")
    assert len(base_p) == 159
    base_c = oracle_chk(b"0000000000", base_p)
    base_rec = make_rec(base_p, base_c)
    for pos in [0, 8, 9, 44, 45, 59, 64, 65, 75, 82, 90, 99, 158, 159, 168, 169]:
        tampered = bytearray(base_rec)
        tampered[pos] ^= 0x01
        if pos == 169:
            # Missing '#' sentinel
            cases.append((f"tamper_sentinel_{pos}", "V", "0000000000", bytes(tampered), 10, 0))
        elif pos >= 159:
            # Tampered checksum field itself (output still equals base_c)
            cases.append((f"tamper_chk_{pos}", "V", "0000000000", bytes(tampered), 10, base_c))
        else:
            exp_t = oracle_chk(b"0000000000", bytes(tampered[:159]))
            cases.append((f"tamper_body_{pos}", "V", "0000000000", bytes(tampered), 10, exp_t))

    # 6. Abnormal inputs under -fec=data
    cases.append(("bad_func_Z", "Z", "0000000000", base_rec, 1, 0))
    cases.append(("bad_func_space", " ", "0000000000", base_rec, 1, 0))
    cases.append(("bad_pchk_alpha", "V", "00000ABCDE", base_rec, 10, 0))
    cases.append(("bad_chk_alpha", "V", "0000000000", base_p + b"ABCDEFGHIJ#", 10, base_c))
    cases.append(("missing_sentinel_C", "C", "0000000000", base_p + b"0000000000!", 10, 0))

    got = call_batch([(c[1], c[2], c[3]) for c in cases])
    fails = 0
    for (label, _, _, _, exp_rc, exp_out), (rc, out) in zip(cases, got):
        if rc != exp_rc or out != exp_out:
            fails += 1
            print(f"{RED}FAIL{RESET} {label}: got=({rc},{out}) exp=({exp_rc},{exp_out})")

    passed = len(cases) - fails
    color = GREEN if fails == 0 else RED
    print(f"{color}{'PASS' if fails == 0 else 'FAIL'}{RESET} DIFF_MAGCHK: TOTAL={len(cases)} PASS={passed} FAIL={fails}")
    return 0 if fails == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
