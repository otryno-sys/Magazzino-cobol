>>SOURCE FORMAT IS FREE
*> ============================================================
*> INDEPENDENT CONTRACT REFERENCE IMPLEMENTATION — NOT APPROVED ORIGINAL
*> Contratto MAGTIME v0.1: parsing e validazione ISO-8601
*>   Input:  AAAA-MM-GGThh:mm:ss+hh:mm (25 byte)
*>   Output: L-UTC (YYYYMMDDHHMMSS UTC), L-TZ (minuti -840..+840),
*>           L-RC (0 = valido, 5 = RC-TS-INVALID)
*>
*> Esegue validazione completa di separatori, calendario gregoriano
*> (inclusi anni bisestili), orario, offset fuso e rollover UTC
*> avanti/indietro su giorno/mese/febbraio/anno (range UTC 1999..2100).
*> ============================================================
IDENTIFICATION DIVISION.
PROGRAM-ID. MAGTIME.

DATA DIVISION.
WORKING-STORAGE SECTION.
01  WS-YYYY-X     PIC X(4).
01  WS-MM-X       PIC X(2).
01  WS-DD-X       PIC X(2).
01  WS-HH-X       PIC X(2).
01  WS-MI-X       PIC X(2).
01  WS-SS-X       PIC X(2).
01  WS-TZ-SIGN    PIC X(1).
01  WS-TZ-H-X     PIC X(2).
01  WS-TZ-M-X     PIC X(2).

01  WS-YYYY       PIC 9(4).
01  WS-MM         PIC 9(2).
01  WS-DD         PIC 9(2).
01  WS-HH         PIC 9(2).
01  WS-MI         PIC 9(2).
01  WS-SS         PIC 9(2).
01  WS-TZ-H       PIC 9(2).
01  WS-TZ-M       PIC 9(2).
01  WS-TZ-ABS     PIC 9(4).
01  WS-TZ-SIGNED  PIC S9(4).

01  WS-CHK-Y      PIC 9(4).
01  WS-CHK-M      PIC 9(2).
01  WS-DIM        PIC 9(2).
01  WS-TOTAL-MIN  PIC S9(5).

01  WS-UTC-R.
    05 WS-U-YYYY  PIC 9(4).
    05 WS-U-MM    PIC 9(2).
    05 WS-U-DD    PIC 9(2).
    05 WS-U-HH    PIC 9(2).
    05 WS-U-MI    PIC 9(2).
    05 WS-U-SS    PIC 9(2).

LINKAGE SECTION.
01  L-ISO         PIC X(25).
01  L-UTC         PIC 9(14).
01  L-TZ          PIC S9(4) SIGN LEADING SEPARATE.
01  L-RC          PIC 9(2).

PROCEDURE DIVISION USING L-ISO L-UTC L-TZ L-RC.
MAIN-PARA.
    MOVE 5 TO L-RC
    MOVE 0 TO L-UTC
    MOVE 0 TO L-TZ

    *> Separatori ISO-8601 obbligatori
    IF L-ISO(5:1) NOT = "-" OR L-ISO(8:1) NOT = "-"
       OR L-ISO(11:1) NOT = "T" OR L-ISO(14:1) NOT = ":"
       OR L-ISO(17:1) NOT = ":" OR L-ISO(23:1) NOT = ":"
       GOBACK
    END-IF
    MOVE L-ISO(20:1) TO WS-TZ-SIGN
    IF WS-TZ-SIGN NOT = "+" AND WS-TZ-SIGN NOT = "-"
       GOBACK
    END-IF

    *> Estrazione e controllo strettamente numerico dei campi
    MOVE L-ISO(1:4)  TO WS-YYYY-X
    MOVE L-ISO(6:2)  TO WS-MM-X
    MOVE L-ISO(9:2)  TO WS-DD-X
    MOVE L-ISO(12:2) TO WS-HH-X
    MOVE L-ISO(15:2) TO WS-MI-X
    MOVE L-ISO(18:2) TO WS-SS-X
    MOVE L-ISO(21:2) TO WS-TZ-H-X
    MOVE L-ISO(24:2) TO WS-TZ-M-X

    IF WS-YYYY-X NOT NUMERIC OR WS-MM-X NOT NUMERIC OR WS-DD-X NOT NUMERIC
       OR WS-HH-X NOT NUMERIC OR WS-MI-X NOT NUMERIC OR WS-SS-X NOT NUMERIC
       OR WS-TZ-H-X NOT NUMERIC OR WS-TZ-M-X NOT NUMERIC
       GOBACK
    END-IF

    MOVE WS-YYYY-X TO WS-YYYY
    MOVE WS-MM-X   TO WS-MM
    MOVE WS-DD-X   TO WS-DD
    MOVE WS-HH-X   TO WS-HH
    MOVE WS-MI-X   TO WS-MI
    MOVE WS-SS-X   TO WS-SS
    MOVE WS-TZ-H-X TO WS-TZ-H
    MOVE WS-TZ-M-X TO WS-TZ-M

    *> Validazione anno/mese/giorno locale
    IF WS-YYYY < 1998 OR WS-YYYY > 2101
       GOBACK
    END-IF
    IF WS-MM < 1 OR WS-MM > 12
       GOBACK
    END-IF
    MOVE WS-YYYY TO WS-CHK-Y
    MOVE WS-MM   TO WS-CHK-M
    PERFORM DAYS-IN-MONTH
    IF WS-DD < 1 OR WS-DD > WS-DIM
       GOBACK
    END-IF

    *> Validazione orario locale e offset fuso (-840..+840 min)
    IF WS-HH > 23 OR WS-MI > 59 OR WS-SS > 59
       GOBACK
    END-IF
    IF WS-TZ-H > 14 OR WS-TZ-M > 59
       GOBACK
    END-IF
    COMPUTE WS-TZ-ABS = WS-TZ-H * 60 + WS-TZ-M
    IF WS-TZ-ABS > 840
       GOBACK
    END-IF
    IF WS-TZ-SIGN = "-"
       COMPUTE WS-TZ-SIGNED = 0 - WS-TZ-ABS
    ELSE
       MOVE WS-TZ-ABS TO WS-TZ-SIGNED
    END-IF

    *> Conversione esatta in UTC: UTC = local - tz_min
    COMPUTE WS-TOTAL-MIN = WS-HH * 60 + WS-MI - WS-TZ-SIGNED
    MOVE WS-YYYY TO WS-U-YYYY
    MOVE WS-MM   TO WS-U-MM
    MOVE WS-DD   TO WS-U-DD
    MOVE WS-SS   TO WS-U-SS

    PERFORM UNTIL WS-TOTAL-MIN >= 0
       ADD 1440 TO WS-TOTAL-MIN
       PERFORM PREV-DAY
    END-PERFORM
    PERFORM UNTIL WS-TOTAL-MIN < 1440
       SUBTRACT 1440 FROM WS-TOTAL-MIN
       PERFORM NEXT-DAY
    END-PERFORM

    COMPUTE WS-U-HH = WS-TOTAL-MIN / 60
    COMPUTE WS-U-MI = FUNCTION MOD(WS-TOTAL-MIN, 60)

    *> Intervallo anno UTC richiesto da MAGJRN_SPEC.md (1999..2100)
    IF WS-U-YYYY < 1999 OR WS-U-YYYY > 2100
       GOBACK
    END-IF

    MOVE WS-UTC-R TO L-UTC
    MOVE WS-TZ-SIGNED TO L-TZ
    MOVE 0 TO L-RC
    GOBACK.

DAYS-IN-MONTH.
    EVALUATE WS-CHK-M
       WHEN 1 WHEN 3 WHEN 5 WHEN 7 WHEN 8 WHEN 10 WHEN 12
          MOVE 31 TO WS-DIM
       WHEN 4 WHEN 6 WHEN 9 WHEN 11
          MOVE 30 TO WS-DIM
       WHEN OTHER
          MOVE 28 TO WS-DIM
          IF FUNCTION MOD(WS-CHK-Y, 4) = 0
             AND (FUNCTION MOD(WS-CHK-Y, 100) NOT = 0
                  OR FUNCTION MOD(WS-CHK-Y, 400) = 0)
             MOVE 29 TO WS-DIM
          END-IF
    END-EVALUATE
    .

PREV-DAY.
    IF WS-U-DD > 1
       SUBTRACT 1 FROM WS-U-DD
    ELSE
       IF WS-U-MM > 1
          SUBTRACT 1 FROM WS-U-MM
       ELSE
          SUBTRACT 1 FROM WS-U-YYYY
          MOVE 12 TO WS-U-MM
       END-IF
       MOVE WS-U-YYYY TO WS-CHK-Y
       MOVE WS-U-MM   TO WS-CHK-M
       PERFORM DAYS-IN-MONTH
       MOVE WS-DIM TO WS-U-DD
    END-IF
    .

NEXT-DAY.
    MOVE WS-U-YYYY TO WS-CHK-Y
    MOVE WS-U-MM   TO WS-CHK-M
    PERFORM DAYS-IN-MONTH
    IF WS-U-DD < WS-DIM
       ADD 1 TO WS-U-DD
    ELSE
       MOVE 1 TO WS-U-DD
       IF WS-U-MM < 12
          ADD 1 TO WS-U-MM
       ELSE
          ADD 1 TO WS-U-YYYY
          MOVE 1 TO WS-U-MM
       END-IF
    END-IF
    .

END PROGRAM MAGTIME.
