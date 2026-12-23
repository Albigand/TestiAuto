# Testi in Auto

App Android che mostra **il testo della canzone che stai ascoltando su Spotify**, a tempo con la
musica, **sullo schermo di Android Auto**.

- Legge da Spotify (o da un altro player) titolo, artista e punto esatto del brano.
- Scarica il testo sincronizzato da [LRCLIB](https://lrclib.net): gratuito, senza account.
- I testi già visti restano salvati sul telefono e funzionano anche senza rete.

**[⬇ Scarica l'app (TestiAuto.apk)](https://github.com/Albigand/TestiAuto/raw/main/TestiAuto.apk)**

> Progetto personale, non collegato a Spotify né a Google. L'app non è sul Play Store: per questo
> l'installazione richiede qualche passaggio in più, da fare una volta sola.
> Alla guida guarda la strada: il testo è pensato per chi viaggia con te.

## Cosa serve

- Un telefono con **Android 8 o successivo** (non funziona con iPhone).
- **Spotify** sul telefono e un'auto con **Android Auto**.

## Installazione

I nomi dei menu possono cambiare un po' da un telefono all'altro. Fai tutto ad auto ferma, o a casa.

### 1. Installa l'app

1. Dal telefono apri questa pagina e tocca **Scarica l'app** qui sopra.
2. Apri il file `TestiAuto.apk` scaricato.
3. Se Android dice che il browser non può installare app, tocca **Impostazioni**, attiva
   **Consenti da questa origine**, torna indietro e tocca **Installa**.
4. Se compare un avviso di Play Protect, è perché l'app non viene dal Play Store: decidi tu se
   fidarti. Il codice è tutto in questa pagina.

### 2. Dai il permesso

1. Apri **Testi in Auto** e tocca **Consenti accesso alle notifiche**, poi attiva *Testi in Auto*.
   Android fa sapere quale brano è in riproduzione solo alle app con questo permesso; l'app non
   legge il contenuto delle notifiche.
2. **Se l'interruttore è bloccato** ("impostazione con restrizioni"): vai in
   **Impostazioni → App → Testi in Auto → ⋮ (in alto a destra) → Consenti impostazioni con
   restrizioni**, poi riprova. La voce compare solo dopo aver provato ad attivare il permesso.
3. Fai partire una canzone su Spotify: nell'app deve comparire il testo che scorre.

### 3. Attivala su Android Auto

Android Auto nasconde le app che non arrivano dal Play Store, finché non lo autorizzi:

1. Apri le impostazioni di **Android Auto** (cerca "Android Auto" nelle Impostazioni del telefono).
2. Scorri in fondo, tocca **Versione** e poi ancora 10 volte sul numero di versione, finché chiede
   di attivare le impostazioni sviluppatore. Conferma.
3. Menu **⋮** in alto a destra → **Impostazioni sviluppatore** → attiva **Origini sconosciute**.
   Lasciala attiva: se la spegni l'app sparisce dall'auto.
4. Torna indietro, apri **Personalizza Avvio app** e controlla che *Testi in Auto* sia spuntata.

### 4. In macchina

1. Collega il telefono all'auto e fai partire Spotify.
2. Apri **Testi in Auto** dal menu delle app di Android Auto.
3. Per il testo grande a tutta larghezza premi **←** in alto a sinistra. Toccando una riga la
   canzone va a quel punto. Il pulsante in basso a destra riporta ai comandi.
4. Nella vista con la mappa, scorri di lato la scheda della musica fino a *Testi in Auto*.

Se il testo è in anticipo o in ritardo (succede col Bluetooth), usa i due pulsanti con le frecce
doppie: ogni tocco lo sposta di mezzo secondo e la correzione resta salvata.

### Aggiornare

Scarica il nuovo `TestiAuto.apk` e installalo sopra quello vecchio: permessi e impostazioni restano.

## Se qualcosa non va

| Problema | Cosa fare |
|---|---|
| L'app non compare sull'auto | Controlla "Origini sconosciute" e "Personalizza Avvio app" (passo 3), poi scollega e ricollega il telefono. |
| "Consenti l'accesso alle notifiche" | Apri l'app sul telefono e dai il permesso (passo 2). |
| "Nessuna musica in riproduzione" | Fai partire una canzone su Spotify. |
| "Testo non trovato" | LRCLIB non ha quel brano: capita con canzoni poco note. |
| "Testo non sincronizzato" | Esiste solo il testo senza i tempi: sull'auto non può seguire la musica. |
| "Nessuna connessione" | Per i brani nuovi serve la connessione dati. |

## Privacy

Per cercare il testo l'app invia a LRCLIB titolo, artista, album e durata del brano. Non ha
pubblicità, account o statistiche.

## Per chi sviluppa

### Cosa accetta Android Auto

Provato con Android Auto 18.2.

| Schermata | Stato installando via USB (Android Auto 18.2, "Origini sconosciute" attiva) |
|---|---|
| **Testo a tutto schermo**: riga cantata (▶) e successiva, sotto canzone e barra di avanzamento; tocco su una riga = vai a quel punto | funziona |
| **Player**: titolo, artista e barra della canzone; riga cantata e successiva nel riquadro | funziona |
| **Finestra** accanto alla mappa: come il player. Android Auto stende un velo sul riquadro, non si può togliere | funziona |
| Schermata piena in stile Spotify (Car App Library) | rifiutata dall'auto: serve l'installazione da Google Play, anche come test interno |
| **Testi e video** (schermo del telefono, solo da fermo) | rifiutata: per ora Google ammette solo i giochi a schermo intero |

La disposizione delle schermate la decide Android Auto.

### Compilare

Apri la cartella in Android Studio, oppure con un JDK 21:

```
gradlew assembleRelease
```

L'APK esce in `app/build/outputs/apk/release/`, firmato con la chiave di sviluppo del tuo PC: per
installarlo sopra a quello scaricato da qui bisogna prima disinstallare l'altro.
Per includere la schermata piena: `gradlew assembleRelease -PfullScreenCarApp`.

Versioni usate: AGP 8.10.1, Kotlin 2.1.21, Gradle 8.14.3, Car App Library 1.7.0, minSdk 26.

### Trasmettere un video (non ancora ammesso da Android Auto)

> Al momento il pulsante è nascosto nell'app (`activity_main.xml`): Android Auto rifiuta la schermata
> «Testi e video», quindi sull'auto la trasmissione non può comparire.

1. Sul telefono apri **Testi in Auto** → **Trasmetti lo schermo all'auto** → scegli una sola app
   (consigliato) o tutto lo schermo.
2. Sul monitor apri **Testi e video**. Metti il telefono in orizzontale per riempire lo schermo.
3. Per finire: **Interrompi trasmissione**, dall'app o dalla notifica.

Il telefono deve restare acceso e sbloccato. Netflix, Prime Video, Disney+ e simili si vedono neri
perché bloccano la cattura dello schermo.

### Com'è fatto il codice

```
app/src/main/java/com/testiauto/
├── media/    MediaTracker: legge brano e posizione da Spotify; LyricsMediaService: app musicale per l'auto
├── lyrics/   LrcLibClient, LrcParser, LyricsRepository (download + cache)
├── core/     LyricsController: stato condiviso tra auto e telefono
├── cast/     CastSession, CastService: trasmissione dello schermo
├── render/   LyricsPainter: testo stile Spotify; LyricsCard: riquadro per il player dell'auto
├── car/      CarAppService, Screen e disegno sulla superficie di Android Auto
└── ui/       MainActivity e anteprima; CarDisplayActivity (Testi e video)
```
