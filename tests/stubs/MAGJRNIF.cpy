*> SYNTHETIC TEST STUB — NOT APPROVED PRODUCTION MODULE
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
