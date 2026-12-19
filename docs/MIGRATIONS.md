# Migrazioni database

Database: `spamfilter.db`, gestito da `SQLiteOpenHelper` con WAL attivo.
Tutte le migrazioni sono non distruttive: nessuna tabella esistente viene cancellata.

## Versione 5 (fasi 2–3)
- `lookup_cache`: aggiunte colonne `expires_at`, `source_id`, `category`, `confidence`, `reports`, `config`, `status`.
- Nuove tabelle:
  - `spam_entries`: chiave+fonte, etichetta, categoria, prima/ultima rilevazione, scadenza, affidabilità, segnalazioni, stato, origine.
  - `spam_history`: storico ritiri/eliminazioni.
  - `source_state`: ultimo successo, ultimo errore, conteggio, ETag, Last-Modified, URL.
- Copia di `spam` in `spam_entries` con fonte `legacy_import`.
- Indici su chiave, fonte e scadenza.

## Versione 6 (fase 4)
- `calls`: aggiunte colonne `decision`, `import_id`, `source`.
- Nuova tabella `call_tombstones` per impedire che chiamate eliminate ricompaiano con l'import automatico.
- Indice univoco parziale su `calls.import_id`.

## Regole
- Le liste personali (`rules`) non vengono modificate dalle fonti esterne.
- Le chiamate esistenti restano valide: i campi nuovi vengono derivati dall'esito.
- Un errore di aggiornamento non elimina i dati presenti.

## Versione 7
- Riparazione idempotente delle colonne della cache mancanti anche su installazioni nuove delle versioni precedenti.
- Le fonti scadute e disattivate non partecipano alla decisione. La tabella legacy resta conservata, ma non viene più utilizzata come fallback permanente.

## Versione 8
- `calls.actual_outcome`: esito osservato nel registro di sistema, separato dalla decisione del filtro.
- `deleted_events` e soglia temporale di importazione: impediscono il ripristino involontario della cronologia cancellata.

## Versione 9
- `temporary_rules`: regole personali a durata limitata. Alla scadenza tornano valide le regole permanenti, senza sovrascriverle.

## Versione 10
- `calls.line_key`: identificatore pseudonimo della linea telefonica, nullable per le chiamate precedenti e per quelle senza account comunicato dal sistema.
- Nessuna modifica alle tabelle personali esistenti.
- Test Android isolato: creazione pulita, migrazione 6→10, conservazione delle chiamate, regole temporanee, scadenze e round-trip backup. Avvio: `./gradlew connectedDebugAndroidTest` su un dispositivo/emulatore autorizzato.
- Controllo host del DDL SQL: `python3 tools/test_schema.py` (non sostituisce il test Android).
