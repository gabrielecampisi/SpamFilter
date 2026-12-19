# SpamFilter

App Android per bloccare le chiamate spam in Italia. Usa CallScreeningService e dati locali, con controllo online opzionale e consenso esplicito.

## Funzioni

- Blocco, rifiuto o silenziamento delle chiamate spam riconosciute.
- Cronologia chiamate con decisione ed esito separati, ricerca, filtri e paginazione.
- Dettaglio numero con statistiche, fonti, ultima decisione e azioni rapidissime.
- Lista nera e lista bianca con regole esatte, prefissi, jolly (`*`, `#`), intervalli e regex.
- Protezione callback, chiamata attesa, ore di quiete e profilo programmato.
- Profili: Consigliato, Massima protezione, Solo contatti, Solo monitoraggio, Disattivato, Personalizzato.
- Motore di reputazione con evidenze, livelli di rischio e soglia configurabile.
- 9 provider online separati, disattivati se a pagamento, con diagnostica.
- Sintesi fonti separate, aggiornamento singolo, solo Wi-Fi, WorkManager, annullamento.
- Import CSV/TXT/JSON/VCF con anteprima e conferma.
- Rilevazione SMS sospetti (solo avviso, non blocca la consegna).
- Esportazione liste personali e cronologia; statistiche.
- Temi Sistema/Chiaro/Scuro/AMOLED; widget, tile e scorciatoia.

## Requisiti

- Android 10 (API 29) o superiore.
- Java 17/18.
- Android SDK 35.

## Build e test

```bash
./gradlew testDebugUnitTest assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Installazione

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Permessi

- `READ_CALL_LOG`, `READ_CONTACTS`
- `RECEIVE_SMS` (avvisi SMS sospetti)
- `POST_NOTIFICATIONS` (notifiche blocchi)
- Ruolo di filtro chiamate Android

## Privacy

Le chiavi API sono cifrate con Android Keystore. Il controllo online parte solo con consenso esplicito. Viene inviato solo il numero chiamante; non nomi, rubrica, cronologia o contenuto SMS. Dettagli in [docs/PRIVACY.md](docs/PRIVACY.md).

## Documentazione

- [CHANGELOG.md](CHANGELOG.md)
- [docs/MIGRATIONS.md](docs/MIGRATIONS.md)
- [docs/FILTERING.md](docs/FILTERING.md)
- [docs/PRIVACY.md](docs/PRIVACY.md)
- [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md)

## Servizi online

In Impostazioni → Online:
- PhoneBlock (token facoltativo)
- Tellows, Should I Answer / Chi sta chiamando, NumeroSicuro, CallFilter (scheda pubblica)
- Quietto (API key; endpoint esterno attualmente non raggiungibile)
- IPQualityScore, Twilio/Nomorobo, CaptainVerify (a pagamento/crediti, disattivati di default)

## Struttura

- `data/`: database, preferenze, regole, motore di decisione.
- `data/providers/`: adapter dei servizi online.
- `data/reputation/`: modello e calcolo del rischio.
- `ui/`: schermate Compose.
- `SpamScreeningService.kt`: filtro chiamate.
- `SmsScreeningReceiver.kt`: rilevazione SMS.
- `SyncWorker.kt`: sincronizzazione WorkManager.

## Repository

https://github.com/gabrielecampisi/SpamFilter

### Backup, linee telefoniche e statistiche
- **Impostazioni → Backup e ripristino:** il file `.sfbackup` contiene dati SQLite, chiavi API, impostazioni portabili e archivi CallFilter presenti. Usa una password di almeno 12 caratteri, conserva il file in un luogo sicuro e prova il ripristino su un dispositivo di test. Non viene conservata la password; i consensi online devono essere rinnovati. Il ripristino sostituisce i dati locali. Le associazioni SIM, i permessi Android e le pause temporanee restano specifici del dispositivo. L'eventuale ripristino degli archivi può richiedere un successivo aggiornamento se la pubblicazione fallisce.
- **Impostazioni → Dual SIM e greylist:** le linee diventano disponibili quando Android inoltra una chiamata con account telefonico. Rinominale a piacere. L'impostazione per linea può aggiungere restrizioni, mai disabilitare il filtro globale. Greylist disattivata di default; opera solo con evidenza di sospetto attuale e sotto la soglia, non su numeri semplicemente sconosciuti.
- **Statistiche:** seleziona 7, 30 o 90 giorni; il grafico giornaliero mostra fino a 14 giorni, gli altri riepiloghi il periodo selezionato.
- Test: `./gradlew testDebugUnitTest`, `python3 tools/test_schema.py`, `./gradlew connectedDebugAndroidTest` (necessario un dispositivo/emulatore). Il runner Android usa database e preferenze isolati da quelli reali.
