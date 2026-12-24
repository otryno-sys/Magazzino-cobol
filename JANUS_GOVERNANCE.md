# JANUS Governance (`J-GOV`)

`J-GOV` è un modulo **indipendente** che controlla permessi, limiti operativi, regole immutabili e approvazioni umane.

## Principio di separazione dei poteri
- Né `J-EVO`, né `J-COR`, né altri moduli possono modificare le regole immutabili di `J-GOV`.
- `JanusDatabase.setPermissionEnabled()` verifica `immutable = 0` sia lato codice sia nella clausola SQL `WHERE`.
- Le modifiche strutturali (es. cambio identità o architettura) inoltrate da `J-EVO` o `J-IDN` vengono automaticamente accodate come richieste `PENDING` in `governance_approvals` e richiedono conferma umana esplicita (`Approva` / `Rifiuta`).

## Regole immutabili (`0.1.0`)
1. `perm_block_self_privilege` — Divieto di auto-assegnazione dei privilegi.
2. `perm_block_arb_cmd` — Divieto di esecuzione di comandi arbitrari sul dispositivo Android.
3. `perm_human_structural` — Obbligo di approvazione umana per modifiche strutturali e all'identità.

## Permessi configurabili dall'utente
- `perm_local_ops` — Lettura/scrittura memorie operative e log locali.
- `perm_external_llm` — Autorizzazione per `J-MOD` a contattare modelli esterni (Ollama/OpenAI-compat).
- `perm_auto_research` — Autorizzazione per `J-RSH` a creare proposte di ricerca autonome.
- `perm_auto_operational_evo` — Autorizzazione per proposte evolutive operative reversibili.

## Audit e tracciabilità
Ogni cambio di permesso, tentativo bloccato, richiesta di approvazione e decisione umana viene registrato in `J-OBS` con livello `AUDIT` o `WARN` e redazione automatica di eventuali credenziali.
