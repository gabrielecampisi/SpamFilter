# Motore di filtro

## Ordine di precedenza (`ScreeningPolicy`)
1. Protezione disattivata o in pausa → consenti con motivo.
2. Lista bianca → consenti.
3. Lista nera personalizzata.
4. Contatto in rubrica ignorato (se "Ignora contatti").
5. Database spam locale.
6. Risultato online con rischio ≥ soglia scelta.
7. Chiamata attesa → consenti.
8. Protezione callback → consenti.
9. Regole euristiche: STIR/SHAKEN fallito, estero, non in rubrica, ore di quiete.
10. Casi incerti: se abilitato, silenzia invece di rifiutare.
11. Modalità solo monitoraggio: consente sempre e registra il motivo.

## Livelli di rischio online
`Affidabile`, `Sconosciuto`, `Sospetto`, `Spam probabile`, `Spam confermato`, `Possibile truffa`.

Soglie selezionabili dall'utente: Sospetto, Spam probabile (default), Spam confermato.

## Pesi delle evidenze
- Regola personale: 100
- Fonte ufficiale: 90
- Più fonti indipendenti: +80
- Segnalazione singola: 50
- Euristica: 30
- Fonte scaduta: 10

Punteggio: ≥90 confermato, ≥70 probabile, ≥40 sospetto. Le percentuali di certezza non sono mostrate.

## Timeout e errori
Il filtro risponde entro circa 3,8 secondi. Se il controllo online non finisce in tempo, la chiamata viene consentita salvo decisione locale già certa. Timeout, errori di autenticazione, di rete e risposte incomplete non sono mai salvati come "nessuna segnalazione".
