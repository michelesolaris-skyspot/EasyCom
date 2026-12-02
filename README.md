# EasyCom — Family Safety & Emergency Companion (Android)

[English](#english) | [Italiano](#italiano)

---

<a name="english"></a>
## 🇬🇧 English

**EasyCom** is a native Android application (Kotlin + Jetpack Compose) designed for family safety and rapid emergency assistance for a minor or consenting relative. It uses a single APK installed on two or more Android phones in **Master** (Parent / Caregiver) and **Slave** (Protected device) roles.

> [!IMPORTANT]
> **Intended Use & Distribution:** EasyCom is built for **private family sideloading (direct APK installation)** with full user/parental consent and transparent permissions (including compatibility with **Google Family Link**). On Android 12+, the system privacy dot in the top-right corner always remains visible when the microphone or camera is active.

---

### 1. Key Features

- **Single App, Multi-Master & Multi-Slave:**
  - Supports **2 or more Masters** (e.g., Mom + Dad) monitoring **1 or more Slaves** (children or relatives) under the same family.
  - All paired Masters receive SOS alerts, battery/GPS warnings, and geofence notifications simultaneously, and can join the same SOS WebRTC audio room together.
- **Live & Adaptive GPS Tracking on OpenStreetMap (`OSMDroid`):**
  - 100% free OpenStreetMap tiles (no Google Maps billing or credit card required).
  - Adaptive update intervals to preserve Slave battery: **4 minutes** when stationary, **20 seconds** when moving, and **8 seconds** in **Live** mode or during an **SOS**.
  - Displays the **last known location + exact timestamp** even if the Slave loses signal or runs out of battery, along with a semi-transparent **GPS accuracy circle** (helpful indoors at school).
- **Device Health & Safe Zones (Geofencing):**
  - Live monitoring of Slave battery percentage, charging status, network type, GPS hardware state, and critical permissions health.
  - Automatic alerts to all Masters when Slave battery drops to **≤ 15%** and **≤ 5%**, if GPS is turned off, or when entering/leaving configured **Safe Zones** (Home, School, Sports).
- **DND-Bypass Wake Alarm (Master → Slave):**
  - Sends a high-priority FCM push that wakes the Slave screen (`FullScreenIntent`) and plays an alarm on `STREAM_ALARM` at 100% volume, overriding Silent and Do Not Disturb.
- **Silent Microphone & Optional Camera (Master → Slave):**
  - Connects WebRTC audio (and optional front/rear camera) with **zero sound, zero connection beeps, and zero vibration** on the Slave (`silent_monitor_channel_v2`, speakerphone strictly muted).
  - Uses a **Hybrid Strategy** (silent foreground bridge when the screen is off or Android 14/15 blocks background mic start; direct service when possible) so the Slave does **not** need to be unlocked.
  - Master UI displays a live **`AUDIO ATTIVO`** status banner, a separate **`Parla`** (Talk) toggle (OFF by default), and a **`Vivavoce / Capsula`** (Speaker / Earpiece) switch.
- **Emergency SOS (Slave → All Masters) + Offline SMS Fallback:**
  - Giant in-app **SOS** button (requires a **2-second press-and-hold** to prevent pocket dials), **Home Screen SOS Widget** (`EasyCom SOS Rapido`), and **Quick Settings Tile** (`SOS Genitore`) with a **3-second cancelable countdown**.
  - Rings a loud DND-bypass siren on **all Masters**, opens bidirectional speakerphone WebRTC audio, and activates **reciprocal 8-second GPS** tracking.
  - **Automatic SMS Fallback:** if mobile data/internet fails to respond within **5.5 seconds**, the Slave automatically sends an SMS with a direct Google Maps link and battery percentage to **all registered Master phone numbers**.
- **3-Level Free-Tier Quota Guard (`Quota 90%`):**
  - Tracks monthly Cloud Functions calls, estimated Realtime Database traffic, and LiveKit WebRTC minutes.
  - At **90%** of any monthly free-tier limit, non-SOS commands pause automatically and ask the Master whether to **stay blocked until the 1st of the month** or **unlock manually**.
  - **SOS Reserved Lane:** emergency SOS remains unblocked up to 98% (and offline SMS fallback never depends on Firebase).
  - Infrastructure safeguards: `maxInstances: 2`, 20 req/min anti-loop rate limit, 1-day Artifact Registry image cleanup, and 1 € Google Cloud budget alert.
- **Email + Password Recovery & Parent PIN Sync:**
  - Masters authenticate with **Email + Password** via Firebase Auth, enabling native password reset emails and automatic full-family recovery on a new phone or reinstall.
  - Any Master can view or reset the Slave **Parent PIN** from the **Famiglia** tab, syncing automatically to all Slaves.

---

### 2. Project Structure & Backend Prerequisites

- `android/` — Native Android app (`com.easycom.app`, Kotlin, Jetpack Compose, `minSdk 26`, `targetSdk 35`).
- `backend/` — Firebase Realtime Database security rules (`database.rules.json`) and Node.js 22 Cloud Functions v2 (`functions/src/index.ts`, `quotaGuard.ts`).
- `ARCHITETTURA_E_PIANO.md` — Full technical architecture and data model.
- `SETUP_FIREBASE_LIVEKIT.md` — Beginner-friendly step-by-step guide to set up **Firebase** (Authentication with both **Anonymous** and **Email/Password** enabled, Realtime Database in `europe-west1`, Blaze plan with 1 € budget alert) and **LiveKit Cloud** (free Build tier), replace `android/app/google-services.json` (template at `android/app/google-services.example.json`), deploy Cloud Functions, and build `app-debug.apk`.

---

### 3. Installing & Setting Up on the Master Phone (e.g., Pixel 8 Pro)

1. Build or copy `android/app/build/outputs/apk/debug/app-debug.apk` to the Master phone (or install via USB with `adb install -r app-debug.apk`).
2. Open **EasyCom** and tap **MASTER (Genitore)**.
3. On first use, choose **Crea Account**, enter your **Email** and **Password** (min. 6 characters), then tap **REGISTRA EMAIL E CONTINUA**.
   - *(If reinstalling or switching phones, simply sign in with your existing Email + Password — or tap **Password dimenticata?** — and your family will be restored automatically).*
4. Choose **Nuova Famiglia**, enter your name (e.g., *Dad*), your phone number (for SMS fallback), and a 4–8 digit **Parent PIN**, then tap **CREA FAMIGLIA E APRI DASHBOARD**.
5. Grant **Location**, **Microphone**, and **Notifications** permissions when prompted. Also go to Android **Settings → Apps → EasyCom** and grant **Do Not Disturb access** so incoming SOS alarms ring even when your phone is on Silent.
6. **Adding a 2nd Master or 1+ Slaves:** open the **Famiglia** tab at the bottom:
   - Tap **`+ Aggiungi Slave`** (enter the child/relative's name) or **`+ 2° Genitore`** (enter the 2nd parent's name) to generate a 6-digit pairing code + QR code valid for 10 minutes.
   - From the same **Famiglia** tab, you can also view or reset the **Parent PIN** at any time.

---

### 4. Installing & Setting Up on the Slave Phone (e.g., Redmi Note 15 / HyperOS)

1. Install the same `app-debug.apk` on the Slave phone *(see Section 5 below if Google Family Link is active)*.
2. Open **EasyCom** and tap **SLAVE (Protetto)**.
3. Enter the **6-digit pairing code** generated on the Master phone (no email or password is required on the Slave) and tap **ASSOCIA E CONFIGURA PERMESSI**.
4. The app opens directly onto the **Help & Configurazione Redmi** screen (protected later by the Parent PIN):
   - **Step 1 — Standard Android Permissions:** tap **Concedi Permessi Base**, then set Location to **Allow all the time** (*Consenti sempre*), and enable **Do Not Disturb**, **Full-Screen Intent**, **Display over other apps (*Mostra sopra altre app*)**, and **Ignore Battery Optimization**.
     > **Android 13–15 Sideloading Tip:** If **Send SMS**, **Do Not Disturb**, or **Display over other apps** appears greyed out/blocked, open Android **Settings → Apps → Manage apps → EasyCom**, tap the top-right **`⋮` menu** (or scroll to the bottom), and select **Allow restricted settings** (*Consenti impostazioni con restrizioni*), then return and grant them.
   - **Step 2 — Xiaomi / Redmi (HyperOS) Mandatory Settings (Quick Links included in-app):**
     1. **Autostart (*Avvio automatico in background*):** enable EasyCom so it survives reboots and standby.
     2. **Battery saver (*Risparmio batteria*):** set explicitly to **No restrictions** (*Nessuna restrizione*).
     3. **Xiaomi Special Permissions (*Altre autorizzazioni*):** set **Display pop-up windows while running in the background** and **Show on Lock screen** to **Always allow**.
     4. **Padlock in Recent Apps:** open the Redmi Recent Apps view, long-press the EasyCom card, and tap the **Padlock** icon so *"Clear all"* does not kill the background service.
   - **Step 4 — Final Check:** tap **`ESEGUI TEST COMPLETO E AVVIA SERVIZIO`** and verify all traffic lights are green.
5. **Add the External SOS Shortcuts:**
   - Long-press an empty area on the Slave's Home Screen → **Widgets** → find **EasyCom SOS Rapido** and drag the large red SOS button onto the main screen.
   - Optionally pull down Quick Settings → **Edit** → add the **SOS Genitore** tile.

---

### 5. Using EasyCom with Google Family Link

EasyCom is designed to stay **100% compatible with Google Family Link** (it does **not** use *Device Owner* mode and does **not** require USB Debugging to stay enabled).

Because Family Link blocks sideloaded APKs and suspends regular apps during Downtime / School Time:
1. **Install / Update APK:** on the parent's phone (Master), open **Google Family Link** → select the child's device → **Device controls** (*Controlli dispositivo*) → temporarily turn **ON** **Apps from unknown sources** (*App da origini sconosciute*), install `app-debug.apk` on the child's phone, then turn it **OFF** again.
2. **Prevent Family Link from suspending EasyCom (Mandatory):**
   - Open **Google Family Link** → **App limits** (*Limiti per le app*) → tap **EasyCom** → enable **Allowed** (*Consentita*) and select **Unlimited time** (*Tempo illimitato*).
   - Under **Schedules** (*Pianificazioni*), open both **Downtime** (*Tempo senza schermo*) and **School time** (*Orario scolastico*) and verify **Allowed apps** (*App consentite*) has **Unlimited apps enabled** (*Le app senza limiti sono attivate*).

---

### 6. Tips for Reliable Daily Use

- **Do a 1–2 Hour Standby Test:** leave the Slave phone locked with the screen off for 1–2 hours, then test **Wake**, **Ascolta** (Silent Mic), **Live 8s**, and **SOS** from the Master to confirm HyperOS isn't killing background execution.
- **Test Offline SMS Fallback:** temporarily turn off Wi-Fi and Mobile Data on the Slave, trigger the Home Widget SOS (without canceling), and verify all Masters receive the Google Maps SMS after ~5.5 seconds.
- **Monitor the Top-Right `Quota %` Badge:** green (0–74%), orange (75–89%), red (≥ 90%). Tap the **Consumi** tab anytime to inspect exact monthly counters.
- **Parent PIN Security:** children cannot open Help/Settings or disable protection without the Parent PIN. If forgotten, any Master can check or change it in **Famiglia**.

---
---

<a name="italiano"></a>
## 🇮🇹 Italiano

**EasyCom** è un'applicazione Android nativa (Kotlin + Jetpack Compose) progettata per la sicurezza familiare e il pronto soccorso di un minore o di un familiare consenziente. Usa un **unico file APK** installabile su due o più telefoni Android nei ruoli **Master** (Genitore) e **Slave** (Dispositivo protetto).

> [!IMPORTANT]
> **Scopo d'uso e Distribuzione:** EasyCom è pensata per l'**installazione privata tramite APK** con pieno consenso e permessi trasparenti (compatibile al 100% con **Google Family Link**). Su Android 12+, il pallino verde di privacy in alto a destra compare sempre per vincolo di sistema quando microfono o fotocamera sono attivi.

---

### 1. Funzionalità Principali

- **App Unica, Multi-Master e Multi-Slave:**
  - Supporta **2 o più Master** (es. Papà + Mamma) che monitorano **1 o più Slave** (figli o parenti) nella stessa famiglia.
  - Tutti i genitori Master ricevono simultaneamente gli allarmi SOS, gli avvisi batteria/GPS e le notifiche di zona sicura, e possono entrare tutti insieme nella stessa stanza audio SOS.
- **GPS Live e Adattivo su Mappa OpenStreetMap (`OSMDroid`):**
  - Mappe OpenStreetMap gratuite al 100% (nessuna fatturazione o carta di credito richiesta per le mappe).
  - Intervalli adattivi per risparmiare batteria sullo Slave: ogni **4 minuti** da fermo, **20 secondi** in movimento, **8 secondi** in modalità **Live** o durante un **SOS**.
  - Mostra sempre l'**ultimo punto noto con orario esatto** anche se lo Slave perde segnale o si scarica, con **cerchio semitrasparente di precisione GPS** (utile al chiuso dentro edifici/scuole).
- **Stato di Salute e Zone Sicure (Geofencing):**
  - Monitoraggio in tempo reale di percentuale batteria, ricarica, rete (Wi-Fi/Mobile), stato GPS e integrità permessi dello Slave.
  - Avvisi automatici a tutti i Master quando la batteria scende sotto **15%** e **5%**, se il GPS viene spento o all'ingresso/uscita dalle **Zone Sicure** (Casa, Scuola, Sport).
- **Suono di "Risveglio" Bypass Non Disturbare (Master → Slave):**
  - Push FCM ad alta priorità che accende lo schermo dello Slave (`FullScreenIntent`) e fa suonare la sveglia (`STREAM_ALARM` al 100%) ignorando Silenzioso e Non Disturbare, mostrando la richiesta di contatto.
- **Microfono Silenzioso e Telecamera Opzionale (Master → Slave):**
  - Apre l'audio WebRTC (e facoltativamente la fotocamera anteriore o posteriore) sullo Slave **senza emettere alcun suono, beep o vibrazione** (`silent_monitor_channel_v2`, altoparlante dello Slave rigorosamente muto).
  - Usa una **Strategia Ibrida** (ponte silenzioso quando lo schermo è spento o Android 14/15 blocca l'avvio da background): **non serve che il telefono Slave sia sbloccato**.
  - Sul Master compare l'indicatore in tempo reale **`AUDIO ATTIVO`**, il tasto separato **`Parla`** (spento di default) e il selettore **`Vivavoce / Capsula`**.
- **Emergenza SOS (Slave → Tutti i Master) + Fallback SMS Offline:**
  - Pulsante gigante **SOS** in app (pressione prolungata di **2 secondi** anti-tocco accidentale), **Widget gigante sulla Home** (`EasyCom SOS Rapido`) e **Riquadro Impostazioni Rapide** (`SOS Genitore`) con **conto alla rovescia di 3 secondi annullabile**.
  - Fa suonare una sirena ad alto volume (bypass DND) su **tutti i Master**, apre l'audio bidirezionale WebRTC in vivavoce e attiva il **GPS reciproco ogni 8 secondi**.
  - **Fallback SMS Automatico:** se manca Internet (nessuna risposta entro **5,5 secondi**), lo Slave invia automaticamente un **SMS** con il link Google Maps dell'ultima posizione GPS e la percentuale di batteria a **tutti i numeri dei genitori Master**.
- **Protezione Soglia Gratuita a 3 Livelli (`Quota 90%`):**
  - Contatore mensile in tempo reale di chiamate Cloud Functions, traffico Database stimato e minuti LiveKit.
  - Al **90%** della fascia gratuita mensile, blocca automaticamente le funzioni ordinarie e chiede al Master se **restare bloccato fino al 1° del mese** oppure **sbloccare manualmente**.
  - **Corsia Riservata SOS:** il tasto di emergenza resta attivo fino al 98% (e l'SMS offline funziona sempre anche senza Firebase).
  - Paracadute Google: `maxInstances: 2`, rate-limit 20 req/min, pulizia automatica immagini Artifact Registry dopo 1 giorno e avviso budget Google Cloud a 1 €.
- **Recupero Account Email + Password e PIN Genitore:**
  - I genitori Master accedono con **Email + Password** su Firebase Auth: se cambi telefono, disinstalli l'app o dimentichi la password, recuperi subito la famiglia via email.
  - Qualsiasi Master può visualizzare o reimpostare il **PIN Genitore** dalla scheda **Famiglia**, sincronizzandolo su tutti gli Slave.

---

### 2. Struttura del Progetto e Prerequisiti

- `android/` — App Android nativa (`com.easycom.app`, Kotlin, Jetpack Compose, `minSdk 26`, `targetSdk 35`).
- `backend/` — Regole Firebase Realtime Database (`database.rules.json`) e Cloud Functions v2 Node.js 22 (`functions/src/index.ts`, `quotaGuard.ts`).
- `ARCHITETTURA_E_PIANO.md` — Architettura tecnica completa e modello dati.
- `SETUP_FIREBASE_LIVEKIT.md` — Guida passo-passo per neofiti per configurare **Firebase** (Authentication con **Anonimo** + **Email/Password** abilitati, Realtime Database in `europe-west1`, piano Blaze con budget alert 1 €) e **LiveKit Cloud** (piano Build gratuito), inserire il proprio `android/app/google-services.json` (modello in `android/app/google-services.example.json`), fare il deploy e compilare `app-debug.apk`.

---

### 3. Come Installare e Configurare sul Telefono Master (es. Pixel 8 Pro)

1. Compila o copia `android/app/build/outputs/apk/debug/app-debug.apk` sul telefono Master (oppure installa via USB con `adb install -r app-debug.apk`).
2. Apri **EasyCom** e scegli **MASTER (Genitore)**.
3. Al primo avvio seleziona **Crea Account**, inserisci **Email** e **Password** (almeno 6 caratteri) e tocca **REGISTRA EMAIL E CONTINUA**.
   - *(Se cambi telefono o reinstalli l'app, ti basta accedere con Email + Password — o usare **Password dimenticata?** — per recuperare subito tutta la famiglia).*
4. Scegli **Nuova Famiglia**, inserisci il tuo nome (es. *Papà*), il tuo numero di telefono (per l'SMS fallback) e un **PIN Genitore** (4–8 cifre), quindi tocca **CREA FAMIGLIA E APRI DASHBOARD**.
5. Concedi i permessi **Posizione**, **Microfono** e **Notifiche**. Apri anche **Impostazioni Android → App → EasyCom** e abilita l'**Accesso a Non Disturbare** così l'allarme SOS del bambino suona anche col telefono in silenzioso.
6. **Aggiungere un 2° Genitore o 1+ Slave:** apri la scheda **Famiglia** in basso:
   - Tocca **`+ Aggiungi Slave`** (inserendo il nome del bambino/parente) oppure **`+ 2° Genitore`** (inserendo il nome dell'altro genitore) per ottenere il codice a 6 cifre + QR valido 10 minuti.
   - Sempre da **Famiglia** puoi visualizzare o cambiare il **PIN Genitore** in qualsiasi momento.

---

### 4. Come Installare e Configurare sul Telefono Slave (es. Redmi Note 15 / HyperOS)

1. Installa lo stesso file `app-debug.apk` sul telefono Slave *(vedi sezione 5 qui sotto se usi Google Family Link)*.
2. Apri **EasyCom** e tocca **SLAVE (Protetto)**.
3. Inserisci il **codice a 6 cifre** generato sul telefono Master (sullo Slave non servono email né password) e tocca **ASSOCIA E CONFIGURA PERMESSI**.
4. L'app apre subito la schermata **Help & Configurazione Redmi** (protetta in seguito dal PIN Genitore):
   - **Punto 1 — Permessi Android Standard:** tocca **Concedi Permessi Base**, poi imposta la Posizione su **Consenti sempre**, e attiva **Non Disturbare**, **Full-Screen**, **Mostra sopra altre app (Sovrapposizione)** ed **Esclusione ottimizzazione batteria**.
     > **Blocco Android 13–15 sugli APK esterni:** se **Invio SMS**, **Non Disturbare** o **Mostra sopra altre app** risultano bloccati o grigiati, apri **Impostazioni del Redmi → App → Gestisci app → EasyCom**, tocca i **3 puntini `⋮` in alto a destra** (o scorri in fondo) → **Consenti impostazioni con restrizioni**, poi torna in EasyCom e concedili.
   - **Punto 2 — Configurazione Obbligatoria Xiaomi / Redmi (HyperOS) con Link Rapidi integrati:**
     1. **Avvio automatico in background (Autostart):** abilita EasyCom.
     2. **Risparmio batteria:** imposta su **Nessuna restrizione**.
     3. **Permessi speciali Xiaomi (*Altre autorizzazioni*):** imposta su **Consenti sempre** sia **Mostra finestre pop-up durante l'esecuzione in background** sia **Mostra sulla schermata di blocco**.
     4. **Lucchetto nelle App Recenti:** apri il selettore app recenti del Redmi, tieni premuto sulla scheda di EasyCom e tocca l'icona del **Lucchetto**, così *"Pulisci tutto"* non chiude l'app.
   - **Punto 4 — Verifica Finale:** tocca **`ESEGUI TEST COMPLETO E AVVIA SERVIZIO`** e controlla che tutti i semafori siano verdi.
5. **Aggiungi il Pulsante SOS fuori dall'app:**
   - Tieni premuto su uno spazio vuoto della Home del Redmi → **Widget** → cerca **EasyCom SOS Rapido** e trascina il pulsante rosso sulla schermata principale.
   - Facoltativamente, nella tendina in alto (**Impostazioni rapide → Modifica**), aggiungi il riquadro **SOS Genitore**.

---

### 5. Cosa Fare se Hai Già Google Family Link Installato

EasyCom è progettata per convivere perfettamente con **Google Family Link** (**non** usa la modalità *Device Owner* e **non** richiede di lasciare attivo il Debug USB).

Poiché Family Link blocca di default gli APK esterni e sospende le app normali durante Riposo / Orario scolastico:
1. **Installazione / Aggiornamento APK:** sul telefono del genitore (Master) apri **Google Family Link** → seleziona il telefono del bambino → **Controlli dispositivo** → attiva temporaneamente **App da origini sconosciute**, installa `app-debug.apk` sul telefono del bambino e poi disattivalo subito.
2. **Evitare che Family Link sospenda EasyCom (Obbligatorio):**
   - Apri **Google Family Link** → **Limiti per le app** → tocca **EasyCom** → attiva **Consentita** e scegli **Tempo illimitato**.
   - In **Pianificazioni**, entra sia in **Tempo senza schermo** sia in **Orario scolastico** e verifica che alla voce **App consentite** sia attivo **Le app senza limiti sono attivate**.

---

### 6. Consigli per Usare l'App in Modo Efficace

- **Fai un test dopo 1–2 ore di standby:** lascia il telefono Slave fermo e bloccato a schermo spento per 1–2 ore, poi prova dal Master **Risveglio**, **Ascolta**, **Live 8s** e **SOS** per avere la certezza che HyperOS non stia limitando il servizio in background.
- **Prova il Fallback SMS:** spegni temporaneamente Wi-Fi e Dati mobili sullo Slave, premi il Widget SOS sulla Home (senza annullare nei 3 secondi) e verifica che entro ~5,5 secondi arrivi l'SMS con il link Google Maps su tutti i telefoni Master.
- **Controlla il badge `Quota %` in alto a destra sul Master:** verde (0–74%), arancione (75–89%), rosso (≥ 90%). Dalla scheda **Consumi** vedi sempre i contatori mensili dettagliati.
- **Sicurezza del PIN Genitore:** il bambino può sempre premere SOS ma non può aprire le impostazioni o chiudere la protezione senza PIN. Se lo dimentichi, lo recuperi o reimposti in 2 secondi dalla scheda **Famiglia** su qualsiasi Master.
