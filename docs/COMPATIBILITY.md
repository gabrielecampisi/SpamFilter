# Compatibilità Android

- Minimo: Android 10 (API 29).
- Target: Android 15 (API 35).
- `CallScreeningService`: richiede il ruolo di filtro chiamate.
- STIR/SHAKEN (`callerNumberVerificationStatus`): disponibile da Android 11 e solo se supportato dall'operatore.
- Silenziamento chiamata (`setSilenceCall`): disponibile da Android 10.
- Numero privato: Android non inoltra sempre al filtro le chiamate anonime/ristrette; l'app mostra la limitazione e rimanda alle impostazioni di sistema.
- SMS: SpamFilter non è app SMS predefinita; rileva solo gli SMS sospetti senza interrompere la consegna.
- Notifiche: su Android 13+ serve il permesso `POST_NOTIFICATIONS`.
- WorkManager: sincronizzazione automatica e manuale, con vincolo opzionale Wi-Fi.
- Widget, tile impostazioni rapide e scorciatoie richiedono il launcher/Android standard.

## Non verificato su dispositivo fisico
Le seguenti funzioni sono state compilate e testate solo con test unitari JVM, non su telefono reale:
- blocco/silenziamento di chiamate reali e tempi di risposta;
- migrazione del database su un'installazione esistente;
- WorkManager in background, widget, tile e notifiche;
- raggiungibilità live dei provider online.
