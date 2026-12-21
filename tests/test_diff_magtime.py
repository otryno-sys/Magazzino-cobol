#!/usr/bin/env python3
"""
Test differenziale indipendente per MAGTIME.
Oracolo basato sulla libreria standard Python datetime.fromisoformat()
con conversione esplicita a UTC e vincoli di dominio MAGJRN_SPEC.md
(formato stretto AAAA-MM-GGThh:mm:ss±hh:mm, offset -840..+840, anno UTC 1999..2100).
"""
from datetime import datetime, timezone
import os
import re
import subprocess
import sys

REPO = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
HARNESS = os.path.join(REPO, "build", "harness_magtime")

GREEN = "\033[32m"
RED = "\033[31m"
RESET = "\033[0m"

ISO_RE = re.compile(r"^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})([+-])(\d{2}):(\d{2})$")


def oracle_magtime(s: str):
    if len(s) != 25:
        return (5, "00000000000000", "+0000")
    m = ISO_RE.match(s)
    if not m:
        return (5, "00000000000000", "+0000")
    yy, mo, dd, hh, mi, ss, sgn, tzh, tzm = m.groups()
    y_i = int(yy)
    tzh_i, tzm_i = int(tzh), int(tzm)
    if y_i < 1998 or y_i > 2101 or tzh_i > 14 or tzm_i > 59:
        return (5, "00000000000000", "+0000")
    tz_abs = tzh_i * 60 + tzm_i
    if tz_abs > 840:
        return (5, "00000000000000", "+0000")
    try:
        dt = datetime.fromisoformat(s)
    except ValueError:
        return (5, "00000000000000", "+0000")
    utc = dt.astimezone(timezone.utc)
    if utc.year < 1999 or utc.year > 2100:
        return (5, "00000000000000", "+0000")
    tz_signed = -tz_abs if sgn == "-" else tz_abs
    return (0, utc.strftime("%Y%m%d%H%M%S"), f"{tz_signed:+05d}")


def build_vectors():
    return [
        # Extreme & standard timezones
        "2026-12-21T12:00:00+00:00",
        "2026-12-21T12:00:00-00:00",
        "2026-12-21T12:00:00+01:00",
        "2026-12-21T12:00:00-01:00",
        "2026-12-21T12:00:00+05:30",
        "2026-12-21T12:00:00-05:30",
        "2026-12-21T12:00:00+05:45",
        "2026-12-21T12:00:00+13:45",
        "2026-12-21T12:00:00-12:00",
        "2026-12-21T14:00:00+14:00",
        "2026-12-21T13:59:59+14:00",
        "2026-12-21T10:00:00-14:00",
        "2026-12-21T10:00:01-14:00",
        "2026-07-01T00:00:00+00:00",
        "2026-07-01T23:59:59+00:00",
        # Day & month rollovers (every month boundary)
        "2026-01-31T23:30:00-01:00",
        "2026-02-01T00:30:00+01:00",
        "2026-02-28T23:30:00-01:00",
        "2026-03-01T00:30:00+01:00",
        "2026-03-31T23:00:00-02:00",
        "2026-04-01T01:00:00+02:00",
        "2026-04-30T23:00:00-03:00",
        "2026-05-01T01:00:00+03:00",
        "2026-05-31T22:00:00-05:00",
        "2026-06-01T02:00:00+05:00",
        "2026-06-30T23:59:59-00:01",
        "2026-07-01T00:00:00+00:01",
        "2026-07-31T20:00:00-10:00",
        "2026-08-01T03:00:00+10:00",
        "2026-08-31T23:30:00-01:30",
        "2026-09-01T00:30:00+01:30",
        "2026-09-30T23:15:00-02:00",
        "2026-10-01T00:15:00+02:00",
        "2026-10-31T23:00:00-02:00",
        "2026-11-01T01:00:00+02:00",
        "2026-11-30T23:00:00-02:00",
        "2026-12-01T01:00:00+02:00",
        # Leap years & century rules
        "2000-02-28T23:30:00-01:00",
        "2000-02-29T00:00:00+00:00",
        "2000-02-29T23:59:59+00:00",
        "2000-03-01T00:30:00+01:00",
        "2024-02-28T23:00:00-02:00",
        "2024-02-29T12:00:00+00:00",
        "2024-02-29T23:00:00-02:00",
        "2024-03-01T00:30:00+01:00",
        "2028-02-29T05:00:00+14:00",
        "2028-02-28T20:00:00-14:00",
        "2100-02-28T23:30:00-01:00",
        "2100-03-01T00:30:00+01:00",
        # Year & UTC domain boundaries (1999..2100)
        "1998-12-31T23:59:59-00:01",
        "1998-12-31T10:00:00-14:00",
        "1998-12-31T09:59:59-14:00",
        "1999-01-01T00:00:00+00:00",
        "1999-01-01T00:00:00+00:01",
        "1999-01-01T13:59:59+14:00",
        "1999-01-01T14:00:00+14:00",
        "2100-12-31T23:59:59+00:00",
        "2100-12-31T23:59:59-00:01",
        "2100-12-31T10:00:00-14:00",
        "2100-12-31T09:59:59-14:00",
        "2101-01-01T00:00:00+00:01",
        "2101-01-01T00:00:00+00:00",
        "2101-01-01T13:59:59+14:00",
        "2101-01-01T14:00:00+14:00",
        "2025-12-31T23:30:00-02:00",
        "2026-01-01T00:30:00+02:00",
        "2026-01-01T05:00:00+14:00",
        "2025-12-31T15:00:00-14:00",
        # Invalid dates & times
        "2026-02-29T12:00:00+00:00",
        "2025-02-29T00:00:00+00:00",
        "2100-02-29T12:00:00+00:00",
        "2026-00-10T12:00:00+00:00",
        "2026-13-01T12:00:00+00:00",
        "2026-01-00T12:00:00+00:00",
        "2026-01-32T12:00:00+00:00",
        "2026-04-31T12:00:00+00:00",
        "2026-06-31T12:00:00+00:00",
        "2026-09-31T12:00:00+00:00",
        "2026-11-31T12:00:00+00:00",
        "2026-12-21T24:00:00+00:00",
        "2026-12-21T25:00:00+00:00",
        "2026-12-21T12:60:00+00:00",
        "2026-12-21T12:00:60+00:00",
        # Out-of-range timezone offsets
        "2026-12-21T12:00:00+14:01",
        "2026-12-21T12:00:00-14:01",
        "2026-12-21T12:00:00+14:59",
        "2026-12-21T12:00:00+15:00",
        "2026-12-21T12:00:00-15:00",
        "2026-12-21T12:00:00+01:60",
        "2026-12-21T12:00:00-01:60",
        "2026-12-21T12:00:00+23:00",
        # Out-of-range years
        "1997-12-31T23:59:59+00:00",
        "2102-01-01T00:00:00+00:00",
        "0000-01-01T00:00:00+00:00",
        "9999-12-31T23:59:59+00:00",
        # Malformed inputs
        "2026-12-21t12:00:00+00:00",  # lowercase 't'
        "2026-12-21 12:00:00+00:00",  # space instead of 'T'
        "2026/12/21T12:00:00+00:00",  # slash separator
        "2026-12-21T12.00.00+00:00",  # dot separator
        "2026-12-21T12:00:00Z     ",   # Z suffix
        "2026-12-21T12:00:00+0000 ",  # missing ':' in tz
        "2026-12-21T12:00:00*00:00",  # invalid tz sign
        "+026-12-21T12:00:00+00:00",  # '+' inside year
        "2026-+2-21T12:00:00+00:00",  # '+' inside month
        "2026-12-2+T12:00:00+00:00",  # '+' inside day
        "2026-12-21T 2:00:00+00:00",  # space inside hour
        "2026-12-21T12:00:00+00:0 ",  # truncated tz
        "                         ",  # all spaces
        "2026-12-21T12:00:00+00:0X",  # alpha char
    ]


def main():
    vecs = build_vectors()
    # Verify exact 25-byte length on every vector
    assert all(len(v) == 25 for v in vecs), [(len(v), v) for v in vecs if len(v) != 25]

    inp = "\n".join(vecs) + "\n"
    p = subprocess.run([HARNESS], input=inp, text=True, capture_output=True, check=True, timeout=30)
    lines = [l for l in p.stdout.splitlines() if l.strip()]
    assert len(lines) == len(vecs), f"len mismatch: {len(lines)} vs {len(vecs)}"

    fails = 0
    for v, line in zip(vecs, lines):
        rc_s, utc_s, tz_s = line.split("|")
        got = (int(rc_s), utc_s, tz_s)
        exp = oracle_magtime(v)
        if got != exp:
            fails += 1
            print(f"{RED}FAIL{RESET} '{v}': got={got} exp={exp}")

    passed = len(vecs) - fails
    color = GREEN if fails == 0 else RED
    print(f"{color}{'PASS' if fails == 0 else 'FAIL'}{RESET} DIFF_MAGTIME: TOTAL={len(vecs)} PASS={passed} FAIL={fails}")
    return 0 if fails == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
