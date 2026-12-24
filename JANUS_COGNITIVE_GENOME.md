# JANUS Cognitive Genome (`J-CGF`)

Il **Cognitive Genome** rappresenta il registro verificabile delle capacità cognitive di JANUS e costituisce la base per il futuro processo di distillazione e fusione in una singola rete neurale proprietaria unificata.

## Categorie di capacità (10 obbligatorie)
1. **Visione** (`VISION`)
2. **Linguaggio** (`LANGUAGE`)
3. **Riconoscimento di simboli** (`SYMBOLS`)
4. **Geometria e spazio** (`GEOMETRY`)
5. **Logica** (`LOGIC`)
6. **Matematica** (`MATH`)
7. **Programmazione** (`PROGRAMMING`)
8. **Pianificazione** (`PLANNING`)
9. **Ricerca** (`RESEARCH`)
10. **Apprendimento** (`LEARNING`)

## Stati del ciclo di vita (6 stati)
- `NON ACQUISITA` — stato iniziale onesto per ogni capacità non ancora acquisita né verificata.
- `IN RICERCA` — individuazione di modelli insegnanti, dataset e letteratura.
- `IN VALUTAZIONE` — esecuzione di benchmark comparativi.
- `IN ACQUISIZIONE` — distillazione/integrazione in corso.
- `INTEGRATA` — capacità verificata e integrata con versione e data di acquisizione.
- `DA MIGLIORARE` — regressione rilevata o prestazioni inferiori al target.

## Campi tracciati per ogni capacità
- `id` stabile (`cap_<categoria>_<suffisso>`)
- `name` e `description`
- `status`
- `sourceModel` (modello insegnante sorgente)
- `benchmark` e `dataset`
- `distillationStatus`
- `license` (condizioni d'uso da verificare prima dell'acquisizione)
- `version`
- `acquiredAt`
- `integrationState`
- `updatedAt`

## Stato iniziale in `v0.1.0`
Tutte le 10 capacità base sono inizializzate come **`NON ACQUISITA`** (`v0.0.0`), in conformità con il principio fondamentale: *ogni capacità dichiarata deve essere verificabile*.
