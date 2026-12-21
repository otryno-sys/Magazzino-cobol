*> ============================================================
*> INDEPENDENT CONTRACT REFERENCE IMPLEMENTATION — NOT APPROVED ORIGINAL
*> Contratto ricostruito da: docs/MAGJRN_SPEC.md sezione 3 e src/MAGJRN.cob.
*> Versione contratto di riferimento: MAGJRNIF v0.1
*> ============================================================

*> Richiesta: 361 byte totali
*>   1        JRQ-FUNC       V/S/H/A/Q/R/K/U
*>   2..201   JRQ-DIR        200 byte (nessun NUL 0x00)
*>   202..237 JRQ-OPID       36 byte UUID
*>   238..262 JRQ-TS-ISO     25 byte AAAA-MM-GGThh:mm:ss+hh:mm
*>   263      JRQ-TYPE       I/C/U/R
*>   264..273 JRQ-MAT        10 byte
*>   274..281 JRQ-QTY        8 byte (S9(7) segno separato)
*>   282..290 JRQ-REF-SEQ    9 byte
*>   291..350 JRQ-REASON     60 byte
*>   351..359 JRQ-FROM-SEQ   9 byte
*>   360..361 JRQ-COUNT      2 byte
01  JRQ-BLOCK.
    05 JRQ-FUNC            PIC X(1).
    05 JRQ-DIR             PIC X(200).
    05 JRQ-OPID            PIC X(36).
    05 JRQ-TS-ISO          PIC X(25).
    05 JRQ-TYPE            PIC X(1).
    05 JRQ-MAT             PIC X(10).
    05 JRQ-QTY             PIC S9(7) SIGN LEADING SEPARATE.
    05 JRQ-REF-SEQ         PIC 9(9).
    05 JRQ-REASON          PIC X(60).
    05 JRQ-FROM-SEQ        PIC 9(9).
    05 JRQ-COUNT           PIC 9(2).

*> Risposta: 3584 byte totali (con JRS-STOCK PIC S9(9) display standard)
01  JRS-BLOCK.
    05 JRS-RC              PIC 9(2).
    05 JRS-RESULT          PIC X(24).
    05 JRS-DIAG            PIC X(80).
    05 JRS-SEQ             PIC 9(9).
    05 JRS-COUNT           PIC 9(9).
    05 JRS-LAST-CHK        PIC 9(10).
    05 JRS-LAST-TS         PIC 9(14).
    05 JRS-STOCK           PIC S9(9) OCCURS 3 TIMES.
    05 JRS-INIT            PIC X(1)  OCCURS 3 TIMES.
    05 JRS-FOUND           PIC X(1).
    05 JRS-TAIL-LEN        PIC 9(3).
    05 JRS-PAGE-N          PIC 9(2).
    05 JRS-PAGE            PIC X(170) OCCURS 20 TIMES.
