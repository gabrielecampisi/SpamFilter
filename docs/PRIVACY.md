# Privacy e sicurezza

## Dati trattati localmente
- Numero chiamante, nome contatto (se disponibile), esito e motivo della decisione.
- Regole personali lista nera/bianca.
- Contatori statistici e cache dei controlli online.
- Mittente e motivo degli SMS sospetti (senza contenuto del messaggio).

## Controllo online
- Parte solo con consenso esplicito e attivazione nelle impostazioni.
- Invia ai provider attivi solo il numero chiamante in formato internazionale.
- Non invia nomi, rubrica, cronologia, contenuto SMS o identificativi del dispositivo.
- Il consenso si può revocare in qualsiasi momento; revocandolo il controllo online si disattiva.
- I provider a pagamento sono disattivati per impostazione predefinita.

## Credenziali
- Le chiavi API sono cifrate con Android Keystore (AES/GCM).
- Al primo avvio dopo l'aggiornamento le chiavi esistenti vengono cifrate automaticamente.
- Le chiavi non sono scritte nei log, nei messaggi di errore o nei backup non cifrati (backup Android disattivato: `allowBackup=false`).

## Connessioni
- Solo HTTPS. I redirect sono limitati e non trasferiscono header sensibili verso host diversi.
- Dimensioni massime: 512 KB per provider, 6 MB per feed, 5 MB per importazione manuale.

## Notifiche
- Canali separati per chiamate bloccate e SMS sospetti.
- Opzione "Notifiche discrete" per nascondere numero e motivo nella schermata bloccata.
