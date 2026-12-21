# SYNTHETIC TEST STUBS — NON SONO I COMPONENTI APPROVATI DI PRODUZIONE

I file in questa directory (`MAGDEF.cpy`, `MAGJRNIF.cpy`, `MAGTIME.cob`, `MAGCHK.cob`) sono **stub sintetici di test** creati per compilare ed eseguire la suite automatica di `MAGJRN` in isolamento finché i quattro componenti reali approvati non vengono caricati in `copy/` e `src/`.

Non copiare questi file in `copy/` o `src/`. Quando i componenti approvati saranno presenti in `copy/MAGDEF.cpy`, `copy/MAGJRNIF.cpy`, `src/MAGTIME.cob` e `src/MAGCHK.cob`, `scripts/build.sh` li utilizzerà automaticamente al posto di questi stub.
