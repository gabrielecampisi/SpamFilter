# SpamFilter

App Android per bloccare le chiamate spam in Italia. Usa CallScreeningService e database locali/online.

## Funzioni

- Blocco automatico delle chiamate spam riconosciute.
- Cronologia chiamate con esito (accettata/chiusa) e nome contatto.
- Lista nera e lista bianca con supporto a jolly (`*`, `#`, intervalli, regex).
- Verifica numero su database locali e servizi gratuiti.
- Sincronizzazione con fonti italiane e internazionali.
- Controllo online: Quietto, PhoneBlock, Tellows e altri.
- Protezione callback e chiamata attesa.
- Ore di quiete.
- Profili di protezione: Consigliato, Strict, Solo contatti, Disattivato, Personalizzato.
- Filtro SMS spam.
- Statistiche e pulizia dati.

## Requisiti

- Android 10 (API 29) o superiore.
- Java 18.
- Android SDK.

## Build

```bash
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Installazione

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Permessi

- `READ_CALL_LOG`, `READ_CONTACTS`
- `RECEIVE_SMS` (filtro SMS)
- `POST_NOTIFICATIONS` (notifiche blocchi)

## Servizi online

Configura le chiavi in Impostazioni → Online:
- Quietto (API key)
- PhoneBlock (token)
- Altri servizi gratuiti senza chiave

## Struttura

- `data/`: database, regole, preferenze, repository.
- `ui/`: schermate Compose.
- `SpamScreeningService.kt`: logica di blocco chiamate.
- `SmsScreeningReceiver.kt`: filtro SMS.

## Repository

https://github.com/gabrielecampisi/SpamFilter
