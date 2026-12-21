*> ============================================================
*> INDEPENDENT CONTRACT REFERENCE IMPLEMENTATION — NOT APPROVED ORIGINAL
*> Contratto ricostruito da: docs/MAGJRN_SPEC.md, docs/MAGJRN_TESTS.md
*> e src/MAGJRN.cob (CLASS-OF-POS, THR-CLASS-OF-POS, simboli RC/MAT/STK/MOV/THR).
*> Versione contratto di riferimento: MAGDEF v0.2
*> ============================================================

*> Codici di ritorno (0..18) — MAGJRN_SPEC.md sezione 10
01  RC-CODES.
    05 RC-OK               PIC 9(2) VALUE 0.
    05 RC-USAGE            PIC 9(2) VALUE 1.
    05 RC-MAT-UNKNOWN      PIC 9(2) VALUE 2.
    05 RC-QTY-INVALID      PIC 9(2) VALUE 3.
    05 RC-INSUFFICIENT     PIC 9(2) VALUE 4.
    05 RC-TS-INVALID       PIC 9(2) VALUE 5.
    05 RC-OPID-CONFLICT    PIC 9(2) VALUE 6.
    05 RC-INIT-EXISTS      PIC 9(2) VALUE 7.
    05 RC-INIT-MISSING     PIC 9(2) VALUE 8.
    05 RC-ADJ-INVALID      PIC 9(2) VALUE 9.
    05 RC-INTEGRITY        PIC 9(2) VALUE 10.
    05 RC-JOURNAL-PARTIAL  PIC 9(2) VALUE 11.
    05 RC-IO-ERROR         PIC 9(2) VALUE 12.
    05 RC-LOCKED           PIC 9(2) VALUE 13.
    05 RC-THRESHOLD-BAD    PIC 9(2) VALUE 14.
    05 RC-TS-ORDER         PIC 9(2) VALUE 15.
    05 RC-ADJ-REF-NOTFOUND PIC 9(2) VALUE 16.
    05 RC-ADJ-REF-MATERIAL PIC 9(2) VALUE 17.
    05 RC-OPID-INVALID     PIC 9(2) VALUE 18.

*> Materiali gestiti (3 codici padded a spazi a 10 byte)
01  MAT-CONSTANTS.
    05 MAT-COUNT           PIC 9(2) VALUE 3.
01  MAT-TABLE-DATA.
    05 FILLER              PIC X(10) VALUE "NITRO     ".
    05 FILLER              PIC X(10) VALUE "CARBOLINE ".
    05 FILLER              PIC X(10) VALUE "KITZINC   ".
01  MAT-TABLE REDEFINES MAT-TABLE-DATA.
    05 MAT-CODE            PIC X(10) OCCURS 3 TIMES.

*> Stato giacenze calcolato in memoria (mai persistito su disco)
01  STK-TABLE.
    05 STK-ENTRY OCCURS 3 TIMES.
       10 STK-ON-HAND      PIC S9(9) VALUE 0.
       10 STK-HAS-INIT     PIC X(1)  VALUE "N".
          88 STK-INIT-DONE           VALUE "S".

*> Record movimenti.dat: 170 byte (+ LF = 171 byte su file)
*> Offset verificati rispetto a CLASS-OF-POS in src/MAGJRN.cob:
*>   1..9     MOV-SEQ       9 cifre
*>   10..45   MOV-OPID      UUID 36 byte (trattini a 18, 23, 28, 33)
*>   46..59   MOV-TS-UTC    YYYYMMDDHHMMSS (14 cifre UTC)
*>   60..64   MOV-TZ-MIN    segno separato (+/-) + 4 cifre (-0840..+0840)
*>   65       MOV-TYPE      I / C / U / R
*>   66..75   MOV-MAT       10 byte (maiuscole o spazio)
*>   76..82   MOV-QTY       7 cifre (valore assoluto)
*>   83..90   MOV-DELTA     segno separato (+/-) + 7 cifre
*>   91..99   MOV-REF-SEQ   9 cifre (0 se nessun riferimento)
*>   100..159 MOV-REASON    60 byte ASCII stampabile (32..126)
*>   160..169 MOV-CHK       10 cifre checksum polinomiale
*>   170      MOV-END       sentinella '#'
01  MOV-REC.
    05 MOV-SEQ             PIC 9(9).
    05 MOV-OPID            PIC X(36).
    05 MOV-TS-UTC          PIC 9(14).
    05 MOV-TZ-MIN          PIC S9(4) SIGN LEADING SEPARATE.
    05 MOV-TYPE            PIC X(1).
       88 MOV-IS-INIT                VALUE "I".
       88 MOV-IS-LOAD                VALUE "C".
       88 MOV-IS-OUT                 VALUE "U".
       88 MOV-IS-ADJ                 VALUE "R".
    05 MOV-MAT             PIC X(10).
    05 MOV-QTY             PIC 9(7).
    05 MOV-DELTA           PIC S9(7) SIGN LEADING SEPARATE.
    05 MOV-REF-SEQ         PIC 9(9).
    05 MOV-REASON          PIC X(60).
    05 MOV-CHK             PIC 9(10).
    05 MOV-END             PIC X(1).

*> Record soglie.dat: 77 byte (+ LF = 78 byte su file, nessun checksum)
*> Offset verificati rispetto a THR-CLASS-OF-POS in src/MAGJRN.cob:
*>   1..9     THR-SEQ       9 cifre
*>   10..45   THR-OPID      UUID 36 byte (trattini a 18, 23, 28, 33)
*>   46..59   THR-TS-UTC    YYYYMMDDHHMMSS (14 cifre UTC)
*>   60..69   THR-MAT       10 byte (maiuscole o spazio)
*>   70..76   THR-MIN       7 cifre soglia minima
*>   77       THR-END       sentinella '#'
01  THR-REC.
    05 THR-SEQ             PIC 9(9).
    05 THR-OPID            PIC X(36).
    05 THR-TS-UTC          PIC 9(14).
    05 THR-MAT             PIC X(10).
    05 THR-MIN             PIC 9(7).
    05 THR-END             PIC X(1).
