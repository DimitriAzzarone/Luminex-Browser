# Luminex Browser V3 Desktop

Browser Android basato su Java, Android WebView, SQLite e interfaccia Android nativa, senza framework o librerie esterne aggiuntive.

Questa versione nasce dal ramo stabile V2 e ne mantiene le funzioni, aggiungendo in modo isolato una modalità desktop persistente per i siti.

## Base tecnica

- package e applicationId: `com.dimitriazzarone.luminex`
- AGP 8.7.3
- compileSdk 35, targetSdk 35, minSdk 24
- Java 17
- Gradle 8.9 nel workflow GitHub Actions

## Funzioni V2 implementate

- tema chiaro, scuro e automatico Android con preferenza persistente
- dimensione interfaccia persistente: compatta, normale o grande
- toolbar adattiva: su telefono mostra indietro, avanti, indirizzo, ricarica e menu; su tablet aggiunge comandi rapidi
- barra indirizzi e pulsanti arrotondati e adatti al touch
- supporto a telefono, tablet, schermi larghi, verticale e orizzontale
- schede multiple con limite configurabile e persistente
- cambio scheda senza distruggere la WebView, chiusura e nuova scheda
- griglia adattiva a 2, 3 o 4 colonne con titolo, URL, chiusura e anteprima Bitmap ottenuta disegnando la WebView; viene mostrato un placeholder se la cattura non è disponibile
- ripristino delle schede aperte tramite URL dopo la riapertura dell'app
- modalità manuale con due pagine affiancate
- cronologia interna SQLite con titolo, URL, data/ora, ricerca, riapertura, eliminazione singola e cancellazione completa
- eliminazione cronologia per ultima ora, oggi, ultimi 7 giorni o intervallo personalizzato per date
- esclusione dalla cronologia di `about:blank`, URL non HTTP/HTTPS e visite duplicate ravvicinate allo stesso URL
- interruttore persistente per disattivare il salvataggio della cronologia
- JavaScript attivabile/disattivabile con preferenza persistente, conferma prima della disattivazione, applicazione immediata alle WebView e ricarica facoltativa
- sessione privata applicativa separata dalle schede normali, senza cronologia interna né salvataggio URL delle schede private, con pulizia di cache e cronologia delle WebView private alla chiusura
- uso di Android Autofill nella WebView senza leggere o salvare password nell'app
- avviso e collegamento alle impostazioni quando nessun servizio Autofill è attivo
- blocco pubblicità prudente e persistente, con confronto host esatto o sottodominio reale, eccezioni per sito, gestione eccezioni, contatore per scheda e totale sessione
- nessun blocco della navigazione principale o delle richieste provenienti dallo stesso host della pagina
- richiesta facoltativa di ricaricare la pagina dopo modifiche al blocco pubblicità
- modalità Lite manuale e persistente, con blocco immagini e riduzione dei cookie di terze parti dove consentito dalla WebView
- WebView mantenute vive durante il cambio scheda, senza pausa automatica di tutte le schede
- ingresso manuale in Picture-in-Picture su Android 8 o superiore quando pagina, dispositivo e sistema lo consentono
- pannello AI con apertura rapida di ChatGPT e Gemini e azioni reali: Riassumi, Spiega in modo semplice, Crea appunti e Crea quiz
- acquisizione del testo selezionato tramite `evaluateJavascript`, oppure inserimento manuale quando non disponibile
- costruzione del prompt, scelta del servizio, conferma esplicita, copia negli appunti e apertura del servizio, senza chiavi API e senza invio automatico
- workflow GitHub Actions attivo anche su `luminex-v2`, con Java 17, Gradle 8.9, build debug reale e upload dell'APK come artifact

## Prima funzione V3 Desktop

- interruttore persistente "Modalità desktop per i siti" nelle impostazioni
- applicazione del profilo desktop a tutte le WebView aperte e alle nuove schede
- ripristino dello User-Agent Android quando la modalità desktop viene disattivata
- conservazione della versione reale di Chromium presente nella WebView del dispositivo
- richiesta esplicita di ricaricare la pagina dopo il cambio di modalità

La modalità desktop modifica lo User-Agent e la disposizione iniziale della pagina, ma non può obbligare un sito a offrire tutte le funzioni della propria versione per PC.

## Limiti tecnici dichiarati

Il blocco pubblicità usa una lista breve e prudente di host pubblicitari. Non è un motore di filtraggio completo e deve essere verificato su siti reali; la priorità è non interferire inutilmente con login, pagamenti e moduli.

Le anteprime delle schede sono catture Bitmap della superficie WebView visibile. Possono non riuscire quando la vista non ha dimensioni valide, il contenuto non è disegnabile in quel momento o la memoria disponibile è insufficiente; in questi casi viene usato un placeholder.

Il ripristino delle schede conserva esclusivamente gli URL. Non ripristina posizione di scorrimento, dati dei moduli, cronologia interna della WebView, sessioni lato sito o stato completo della pagina.

Android Autofill dipende dal servizio scelto dall'utente, dalla versione di Android, dalla WebView e dalla struttura del sito. Luminex non legge e non conserva password.

Picture-in-Picture è soltanto manuale. La WebView non espone un controllo universale e affidabile della riproduzione multimediale dei siti, quindi non vengono creati MediaSession, notifiche o pulsanti falsi scollegati dal contenuto. Audio o video in background possono continuare solo quando Android, WebView e il sito lo consentono.

Il pannello AI non è un'integrazione API. Luminex costruisce il prompt e lo copia negli appunti; il servizio viene aperto, ma l'utente deve controllare, incollare e inviare manualmente.

La sessione privata è una separazione applicativa delle schede e della cronologia interna. Non equivale a Chrome Incognito: Android WebView usa componenti condivisi e CookieManager non offre, in questa struttura, un contenitore cookie isolato per sessione. Per evitare di cancellare accessi delle schede normali, la chiusura privata pulisce cache e cronologia delle WebView private ma non elimina globalmente tutti i cookie dell'app.

## Funzioni future / non ancora implementate

- ripristino completo di scroll, moduli e back stack delle singole WebView
- backend AI protetto e integrazione tramite API ufficiali
- invio automatico di testo o URL a ChatGPT o Gemini
- controlli multimediali Android e riproduzione in background garantita
- aggiramento delle protezioni dei siti, download di contenuti o separazione audio/video, che non sono obiettivi del progetto

## Verifica della compilazione

Il Gradle 9.0 eventualmente installato in Termux può essere incompatibile con AGP 8.7.3 e non deve essere considerato la verifica principale del progetto.

Il workflow `.github/workflows/android.yml` usa Java 17 e Gradle 8.9, verifica prima il progetto con `gradle projects --stacktrace`, quindi compila i push sui rami `main`, `codex/luminex-browser` e `luminex-v2`, oltre alle pull request verso `main` e `luminex-v2`. L'APK debug viene caricato come artifact. La verifica principale è il risultato reale dei log GitHub Actions; il progetto non deve essere dichiarato compilato finché il workflow non restituisce `BUILD SUCCESSFUL`.

## Download di file

Luminex usa il `DownloadManager` di Android per accodare download esplicitamente richiesti dall'utente da normali URL HTTP o HTTPS. I file vengono salvati nella cartella pubblica **Download** del dispositivo e restano visibili nel gestore Download Android. Quando disponibili, la richiesta trasferisce il `User-Agent`, i cookie di sessione della WebView e un `Referer` HTTP/HTTPS valido. Il nome è ricavato dall'URL o dall'header `Content-Disposition`, quindi PDF, ZIP e documenti normali sono supportati quando il server espone un URL realmente scaricabile.

Su Android 7, 8 e 9 viene richiesto il solo permesso di scrittura legacy necessario alla cartella Download pubblica; il permesso è limitato nel Manifest a `maxSdkVersion="28"`. Android 10 e versioni successive non ricevono questa richiesta. Non vengono richiesti `READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE` o accesso generale ai file.

I download avviati esplicitamente durante una sessione privata possono essere salvati, ma non vengono registrati nella cronologia interna di Luminex. Il file rimane comunque visibile nella cartella Download e nel gestore Download Android.

Il listener standard non gestisce automaticamente URL `blob:`, `data:` o `file:`, contenuti DRM, streaming segmentato, file prodotti soltanto da JavaScript, richieste che richiedono POST o download impediti dal sito. Luminex mostra un limite chiaro per schemi non HTTP/HTTPS e non tenta di aggirare protezioni, estrarre audio/video o bypassare DRM. Il supporto non può essere garantito quando il sito impedisce il download o richiede un flusso diverso da una normale richiesta GET.
