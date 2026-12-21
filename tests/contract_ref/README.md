# INDEPENDENT CONTRACT REFERENCE IMPLEMENTATIONS — NOT APPROVED ORIGINALS

I file in questa directory (`MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob`, `MAGCHK.cob`) sono **implementazioni indipendenti di riferimento del contratto tecnico** derivate da:
- `docs/MAGJRN_SPEC.md`
- `docs/MAGJRN_TESTS.md`
- `src/MAGJRN.cob` (riferimenti `COPY`, `CALL`, layout posizionali in `CLASS-OF-POS` / `THR-CLASS-OF-POS` e `RC-*`).

**NON sono i quattro componenti originali approvati** (`copy/MAGDEF.cpy` v0.2, `copy/MAGJRNIF.cpy` v0.1, `src/MAGTIME.cob` v0.1, `src/MAGCHK.cob` v0.1).

## Modello di verifica a 4 livelli

1. **Livello 1 — Compatibilità con sorgenti originali approvati:** attualmente **NON verificabile** per `MAGDEF`/`MAGJRNIF`/`MAGTIME`/`MAGCHK` (file autentici non presenti). Verificato per `src/mag_posix.c` e `src/MAGJRN.cob` standalone.
2. **Livello 2 — Compatibilità con implementazioni indipendenti del contratto (`tests/contract_ref/`):** include validazione ISO-8601 completa con conversione timezone -> UTC e rollover calendario/bisestili (`MAGTIME.cob`), checksum polinomiale con controlli rigorosi di `L-FUNC`/`MOV-END`/`L-PCHK` (`MAGCHK.cob`), e layout completi documentati (`MAGDEF.cpy`, `MAGJRNIF.cpy`).
3. **Livello 3 — Compatibilità con stub minimali legacy (`tests/stubs/`):** mantenuta intatta per regressione storica.
4. **Livello 4 — Aspetti ancora non verificati:** identità byte-per-byte di nomi/PIC/offset dei copybook originali, eventuale ordine esatto di concatenazione in `MAGCHK.cob` v0.1 autentico (es. vettori `G6`/`R7` reali), esecuzione nativa ARM64.

Non copiare questi file in `copy/` o `src/`. Usare `./scripts/build.sh --prod` per una build di produzione rigorosa che rifiuta qualunque sostituto.
