>>SOURCE FORMAT IS FREE
*> ============================================================
*> INDEPENDENT CONTRACT REFERENCE IMPLEMENTATION — NOT APPROVED ORIGINAL
*> Contratto MAGCHK v0.1: checksum polinomiale incatenato per movimenti.dat
*>   Parametri: seme = 5381, moltiplicatore = 257, modulo = 4294967291
*>   Ingresso:  L-FUNC ("C" calcola, "V" verifica), L-REC (170 byte),
*>              L-PCHK (10 cifre checksum precedente)
*>   Uscita:    L-OUT (10 cifre checksum calcolato),
*>              L-RC (0 = OK, 1 = uso/func invalida, 10 = integrita')
*> ============================================================
IDENTIFICATION DIVISION.
PROGRAM-ID. MAGCHK.

DATA DIVISION.
WORKING-STORAGE SECTION.
01  WS-ACC       PIC 9(18) COMP-5.
01  WS-B         PIC 9(4)  COMP-5.
01  WS-I         PIC 9(4).
01  WS-PREV      PIC X(10).
01  WS-EXP       PIC 9(10).

LINKAGE SECTION.
01  L-FUNC       PIC X(1).
01  L-REC        PIC X(170).
01  L-PCHK       PIC 9(10).
01  L-OUT        PIC 9(10).
01  L-RC         PIC 9(2).

PROCEDURE DIVISION USING L-FUNC L-REC L-PCHK L-OUT L-RC.
MAIN-PARA.
    MOVE 0 TO L-OUT
    IF L-FUNC NOT = "C" AND L-FUNC NOT = "V"
       MOVE 1 TO L-RC
       GOBACK
    END-IF
    IF L-PCHK NOT NUMERIC
       MOVE 10 TO L-RC
       GOBACK
    END-IF
    IF L-REC(170:1) NOT = "#"
       MOVE 10 TO L-RC
       GOBACK
    END-IF

    MOVE 5381 TO WS-ACC
    MOVE L-PCHK TO WS-PREV
    PERFORM VARYING WS-I FROM 1 BY 1 UNTIL WS-I > 10
       COMPUTE WS-B = FUNCTION ORD(WS-PREV(WS-I:1)) - 1
       COMPUTE WS-ACC = FUNCTION MOD(WS-ACC * 257 + WS-B, 4294967291)
    END-PERFORM
    PERFORM VARYING WS-I FROM 1 BY 1 UNTIL WS-I > 159
       COMPUTE WS-B = FUNCTION ORD(L-REC(WS-I:1)) - 1
       COMPUTE WS-ACC = FUNCTION MOD(WS-ACC * 257 + WS-B, 4294967291)
    END-PERFORM

    MOVE WS-ACC TO WS-EXP
    MOVE WS-EXP TO L-OUT
    IF L-FUNC = "C"
       MOVE 0 TO L-RC
    ELSE
       IF L-REC(160:10) = WS-EXP
          MOVE 0 TO L-RC
       ELSE
          MOVE 10 TO L-RC
       END-IF
    END-IF
    GOBACK.

END PROGRAM MAGCHK.
