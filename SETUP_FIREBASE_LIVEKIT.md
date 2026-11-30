# Guida Passo-Passo per Configurare EasyCom (Per Neofiti)

Questa guida ti accompagna dall'inizio alla fine per collegare i **2 unici account gratuiti necessari** (**Firebase** e **LiveKit Cloud**), impostare la protezione anti-spese e installare l'APK sui due telefoni (**Pixel 8 Pro** e **Redmi Note 15**).

---

## Passo 1 — Creare il progetto Firebase (Account Google)

1. Vai su [console.firebase.google.com](https://console.firebase.google.com/) ed entra con il tuo account Google.
2. Clicca su **Crea un progetto** → chiamalo `EasyCom` (puoi disattivare Google Analytics per semplicità).
3. Nel menu a sinistra attiva questi **3 servizi**:
   - **Sicurezza → Authentication → Metodo di accesso** → attiva **Anonimo (Anonymous)** (per i telefoni Slave) **E** clicca **Aggiungi nuovo provider → Email/Password → Abilita → Salva** (per i telefoni Master e recupero password/famiglia).
   - **Build → Realtime Database** → *Crea database* → scegli regione **Europe (europe-west1)** → avvia in modalità bloccata (le regole sicure le caricheremo al Passo 4).
   - **Engage / Messaging** (Cloud Messaging è già attivo di default sul progetto).

### Scaricare `google-services.json` per l'App Android
1. Nella pagina principale del progetto Firebase clicca sull'icona **Android** (*Aggiungi app Android*).
2. Nome pacchetto Android: **`com.easycom.app`** (esattamente così, tutto minuscolo).
3. Scarica il file `google-services.json`.
4. Copia questo file nella cartella del progetto sostituendo quello segnaposto:
   `android\app\google-services.json`

---

## Passo 2 — Attivare Blaze + Protezione Costi (Budget Alert 1 € + Pulizia Artifact Registry)

Per poter pubblicare le **Cloud Functions** serve passare al piano **Blaze** (a consumo). L'app EasyCom integra già il **blocco automatico al 90%** lato codice, ma aggiungiamo anche questi 2 paracadute su Google:

1. In basso a sinistra nella console Firebase clicca su **Aggiorna** (accanto a *Spark*) e passa a **Blaze** collegando una carta (anche prepagata).
2. **Imposta l'avviso Budget a 1 €:**
   - Vai su [console.cloud.google.com/billing](https://console.cloud.google.com/billing) → seleziona il tuo account di fatturazione → **Budget e avvisi** → **Crea budget**.
   - Importo: **1 €** al mese, avvisi email al 50%, 90% e 100%.
3. **Pulizia automatica Artifact Registry (evita costi residui di deploy):**
   - Su Google Cloud Console cerca **Artifact Registry** → apri il repository `gcf-artifacts` (compare dopo il primo deploy) → **Modifica repository** → **Criteri di pulizia** → imposta l'eliminazione automatica delle immagini più vecchie di **1 giorno** (mantenendo solo l'ultima versione).

---

## Passo 3 — Creare l'account gratuito LiveKit Cloud (Audio / Video)

1. Vai su [cloud.livekit.io](https://cloud.livekit.io/) e crea un account gratuito (piano **Build** — **0 €/mese**, nessuna carta richiesta).
2. Crea un nuovo progetto chiamato `EasyCom`.
3. Entra in **Settings → Keys** e annota questi **3 valori**:
   - `LIVEKIT_URL` (es. `wss://easycom-xxxxxx.livekit.cloud`)
   - `LIVEKIT_API_KEY`
   - `LIVEKIT_API_SECRET`

---

## Passo 4 — Pubblicare Database Rules e Cloud Functions

Apri **PowerShell** sul tuo PC Windows ed esegui questi comandi uno alla volta:

```powershell
# 1. Installa Firebase CLI (una sola volta)
npm install -g firebase-tools

# 2. Accedi al tuo account Google
firebase login

# 3. Entra nella cartella backend del progetto
cd "c:\Users\miche\Dropbox\WORK\_DEV\APP EasyCom\backend"

# 4. Collega il tuo progetto Firebase appena creato
firebase use --add

# 5. Salva i 3 segreti di LiveKit su Firebase (non finiranno mai nell'APK!)
firebase functions:secrets:set LIVEKIT_URL
firebase functions:secrets:set LIVEKIT_API_KEY
firebase functions:secrets:set LIVEKIT_API_SECRET

# 6. Pubblica le regole sicure del database e le Cloud Functions
firebase deploy --only database,functions
```

---

## Passo 5 — Compilare l'APK e Installarlo sui Due Telefoni

Dopo aver messo il tuo vero `google-services.json` in `android\app\google-services.json`:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\miche\AppData\Local\Android\Sdk"
cd "c:\Users\miche\Dropbox\WORK\_DEV\APP EasyCom\android"
.\gradlew.bat assembleDebug
```

Troverai l'APK pronto in:
`android\app\build\outputs\apk\debug\app-debug.apk`

### Installazione su Pixel 8 Pro (1° Master) e su un eventuale 2° Master
1. Copia `app-debug.apk` sul Pixel 8 Pro (o installalo via cavo con `adb install -r app\build\outputs\apk\debug\app-debug.apk`).
2. Apri **EasyCom** → scegli **MASTER (Genitore)** → crea l'account con **Email e Password** → scegli **Nuova Famiglia**, inserisci nome, numero telefono (per l'SMS fallback) e il **PIN Genitore**.
3. Per aggiungere un **2° Genitore** o un **nuovo Slave**, entra nella scheda **Famiglia** → tocca **+ 2° Genitore** oppure **+ Aggiungi Slave** per generare un codice a 6 cifre (valido 10 minuti). Da **Famiglia** puoi anche vedere e reimpostare il PIN Genitore in qualsiasi momento.

### Installazione su Redmi Note 15 (Slave con Google Family Link)
1. Sul tuo **Pixel 8 Pro** apri l'app **Google Family Link** → seleziona il telefono del bambino → **Controlli dispositivo** → attiva temporaneamente **App da origini sconosciute**.
2. Installa `app-debug.apk` sul **Redmi Note 15**, poi richiudi *App da origini sconosciute* su Family Link.
3. Apri **EasyCom** sul Redmi → scegli **SLAVE (Bambino)** → inserisci il **codice a 6 cifre** mostrato sul Pixel.
4. Si aprirà subito la schermata **Help & Configurazione Redmi**:
   - Tocca **Concedi Permessi Base**, imposta la posizione su **Consenti sempre**, abilita **Non Disturbare**, **Full-Screen** e **Esclusione batteria**.
   - Usa i **link rapidi Xiaomi/HyperOS** nella stessa pagina per abilitare:
     1. **Avvio automatico (Autostart)**
     2. **Risparmio batteria → "Nessuna restrizione"**
     3. **Permessi speciali Xiaomi** (*Mostra finestre pop-up in background* + *Mostra sulla schermata di blocco*)
   - Metti il **Lucchetto** su EasyCom nelle app recenti del Redmi.
   - Aggiungi sulla Home del Redmi il **Widget gigante SOS** (*EasyCom SOS Rapido*).

---

## Checklist Test di Validazione (Fase 0 — Prima dell'Uso Reale)

1. Lascia il **Redmi Note 15** fermo a schermo spento per **1–2 ore** in standby profondo.
2. Dal **Pixel 8 Pro (Master)** verifica:
   - Aggiornamento posizione GPS + cerchio di accuratezza + percentuale batteria.
   - Comando **Risveglio**: il Redmi suona anche con Silenzioso e Non Disturbare attivi.
   - Comando **Ascolta**: il microfono si apre **senza alcun suono o vibrazione** sul Redmi (sia a schermo spento sia a schermo acceso).
   - Comando **Video**: verifica comportamento della fotocamera (a schermo acceso e spento).
   - **Tasto SOS** (in app + Widget Home): sirena sul Pixel + audio bidirezionale vivavoce + invio SMS automatico se disattivi Wi-Fi e dati sul Redmi.
