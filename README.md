# Luminex Browser

Browser Android leggero a scheda singola.

## Funzioni

- ricerca e barra indirizzi
- navigazione avanti e indietro
- pagina iniziale e ricarica
- modalità Lite
- blocco cookie di terze parti
- recupero automatico del processo WebView
- gestione dei segnali di memoria insufficiente
- controllo AI: pulsante AI per far leggere e comandare il browser da ChatGPT, Codex o Claude tramite il server `luminex-ai-control-server`

## Controllo AI

1. Pubblicare il server `luminex-ai-control-server` su Cloudflare.
2. Nell'app, tenere premuto il pulsante AI e inserire l'indirizzo https del server e il `DEVICE_TOKEN`.
3. Premere AI: compare la spunta e lo schermo resta acceso. L'app deve restare aperta in primo piano.
4. Dal client AI collegato al server (strumenti `apri_sito`, `leggi_pagina`, ...) si comanda il browser.

Il token viene salvato soltanto sul dispositivo. La modalità Lite viene disattivata perché la lettura delle pagine richiede JavaScript.

## Creazione APK

Aprire la scheda Actions su GitHub, scegliere Build Luminex APK e premere Run workflow.

Al termine, scaricare l'artifact Luminex-Browser-APK.
