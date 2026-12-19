# Changelog

## 1.3 — 2026-12-19
- Download: la riga del file sparisce quando il download è completato.

## 1.2 — 2026-12-19
- Download: la barra di avanzamento sparisce quando un file è completato.
- Chiamate: il suggerimento sul prefisso si può chiudere e resta chiuso.

## 1.1 — 2026-12-19 — revisione fasi 1–10

### Fase 1 — Bug critici
- Costante STIR/SHAKEN corretta (`Call.Details`).
- Stato protezione reale (attivo, disattivato, in pausa, ruolo mancante, permessi mancanti, database non disponibile, problemi online).
- Budget massimo di risposta del filtro sotto 5 secondi, con timeout parziali.
- Normalizzazione numeri E.164, numeri italiani senza prefisso, brevi e alfanumerici.
- Protezione callback con memoria limitata e scadenza; chiamata attesa con scadenza.
- Profili deterministici; regole avanzate (esatto, prefisso, jolly, intervallo, regex) con validazione.
- Filtro SMS in sola rilevazione, senza interrompere la consegna.
- Numero privato: limitazione mostrata e rimando alle impostazioni di sistema.

### Fase 2 — Motore antispam e servizi online
- `ReputationResult` strutturato: categoria, rischio, fonti, evidenze, segnalazioni, data, affidabilità.
- Pesi spiegabili per regole personali, fonti ufficiali, segnalazioni multiple/singole, fonti scadute, euristiche.
- Cache centralizzata con scadenza, limite elementi e firma della configurazione provider.
- Timeout ed errori non salvati come risultati negativi.
- 9 adapter separati con interfaccia `SpamProvider`, HTTPS obbligatorio, limite risposta, timeout.
- Servizi a pagamento disattivati di default (IPQualityScore, Twilio/Nomorobo, CaptainVerify).
- Deduplicazione richieste, pool fisso, rate limit, backoff, circuit breaker, diagnostica.
- Verifica manuale forzata; soglia di rischio e modalità silenziosa per i casi incerti.

### Fase 3 — Database, sincronizzazione e importazioni
- DB v5: fonti spam con prima/ultima rilevazione, scadenza, affidabilità, stato, storico.
- Migrazione non distruttiva del vecchio database spam.
- Fonti attivabili, aggiornabili e cancellabili singolarmente; ritiro con storico.
- Lista bianca e nera personali sempre separate e non sovrascrivibili.
- Sync manuale e automatico con WorkManager: job unico, avanzamento, annullamento, solo Wi-Fi, ETag/Last-Modified.
- Import CSV/TXT/JSON/VCF con parser CSV corretto, limiti 5 MB/200.000 righe e anteprima.

### Fase 4 — Cronologia, statistiche, dati
- DB v6: decisione separata dall'esito, identificativo stabile di importazione, tombstones.
- Import incrementale dalla cronologia di sistema senza duplicati né chiamate ricomparse.
- Paginazione della cronologia (oltre il limite fisso di 500).
- Dettaglio numero con statistiche, fonti, ultima decisione e azioni (verifica, liste, rimozione, copia, condivisione, dialer con conferma, eliminazione).
- Statistiche dettagliate (analizzate, rifiutate, silenziate, consentite, importate, esiti).
- Esportazione liste personali e cronologia CSV.

### Fase 5 — Sicurezza e privacy
- Chiavi API cifrate con Android Keystore (AES/GCM) e migrazione delle chiavi esistenti.
- Consenso esplicito prima del controllo online, revoca e informativa sui dati inviati.
- Solo HTTPS con controllo dei redirect; limiti dimensione risposta.
- Notifiche discrete per schermata bloccata.

### Fase 6–7 — UI e nuove funzioni
- Temi Sistema/Chiaro/Scuro/AMOLED.
- Profilo programmato con fascia oraria, mezzanotte e ora locale.
- Azione "Non è spam" con eccezione permanente in lista bianca.
- Simulatore motore senza effetti collaterali; centro diagnostico.
- Widget 2x2 con stato reale e pausa/riattiva; tile nelle impostazioni rapide; scorciatoia app.

### Fase 8–10 — Architettura, test, documentazione
- Test unitari estesi (normalizzazione, regole, policy, reputazione, adapter, import, profilo programmato).
- Documentazione in `docs/` e README aggiornato.
- Nessun commit o pubblicazione automatica.

## 1.1 — 2026-12-19 — revisione successiva

- Download fonti in parallelo (massimo quattro) e archivi CallFilter completo/delta in parallelo, con pubblicazione ordinata dei file validati.
- Stato condiviso per ogni trasferimento: attesa, avanzamento, byte scaricati, completamento ed errore; barra indeterminata quando il server non indica la dimensione.
- DB v9: riparazione cache, validità delle fonti, esito effettivo delle chiamate, regole personali temporanee e protezione dalla ricomparsa dei record cancellati.
- Watchdog del filtro chiamate, correzioni dei profili programmati e rilevazione SMS in background.
- Credenziali senza fallback in chiaro; test provider senza alterare la configurazione reale; protezione dei limiti di richiesta concorrenti.
- Home con stato di protezione, statistiche separate e azioni rapide; contrasto del tema rivisto.
- Nessuna selezione delle categorie spam introdotta.

## 1.1 — 2026-12-19 — evoluzione completa

- Backup portabile cifrato: database, liste, cronologia, impostazioni, credenziali e archivi offline; ripristino con conferma e verifica autenticata prima del commit.
- Dual SIM: profili più rigorosi per gli account telefonici comunicati da Android, nomi personalizzabili, attribuzione nella cronologia e statistiche. Le categorie rimangono tutte attive.
- Greylist opzionale: sospetti sotto soglia silenziati; nuova evidenza entro 24 ore comporta il blocco, senza modificare le liste permanenti.
- Statistiche: finestre 7/30/90 giorni, distribuzione decisioni, fasce orarie e riepilogo per linea.
- Impostazioni: nuove sezioni dedicate a backup e Dual SIM/greylist, navigazione a schede.
- Database v10 e test Android isolati; validazione estesa degli archivi CallFilter e fase di verifica visibile.
