# APP EasyCom — Documento di Architettura e Piano di Sviluppo

> [!NOTE]
> Questo documento definisce l'architettura tecnica definitiva, il sistema di protezione dei costi su Firebase e il piano operativo di sviluppo per **EasyCom**, un'applicazione Android nativa pensata per la sicurezza e il soccorso di un minore consenziente, installata tramite **APK privato** su **Pixel 8 Pro (Master)** e **Redmi Note 15 (Slave)** con **Google Family Link** attivo.

---

## 1. Panoramica del Progetto e Requisiti Confermati

- **Formato applicativo:** Un'unica app Android nativa (**EasyCom**) in **Kotlin + Jetpack Compose**, con selezione del ruolo (**Master** o **Slave**) alla prima configurazione, supporto nativo **Multi-Master** (2+ genitori con Email+Password e recupero automatico su Firebase) e **Multi-Slave** (più figli/parenti monitorati sulla stessa mappa), con blocco delle modifiche sullo Slave tramite **PIN genitore** (recuperabile e reimpostabile da qualsiasi Master).
- **Scenario d'uso:** Protezione e pronto intervento per minore.
- **Dispositivi target:**
  - **Master:** Google Pixel 8 Pro (Android stock).
  - **Slave:** Xiaomi Redmi Note 15 (Xiaomi HyperOS) con **Google Family Link attivo**.
- **Vincoli derivanti da Family Link:**
  - Non si utilizza la modalità *Device Owner* (incompatibile con Family Link) né il Debug USB permanente.
  - Tutte le autorizzazioni vengono concesse in modo trasparente in fase di configurazione iniziale guidata.
- **Distribuzione:** **APK privato** (sideloading diretto su entrambi i telefoni, nessun vincolo di revisione Play Store per funzioni di soccorso/ascolto o fallback SMS).
- **Mappa:** **OpenStreetMap** tramite **OSMDroid** (100% gratuita, nessuna API key né carta di credito richiesta).
- **Funzionalità extra confermate fin da subito:** **Fallback automatico via SMS** (in assenza di Internet) e **Zone Sicure (Geofencing)** per Casa/Scuola/Sport.

---

## 2. Architettura di Sistema e Stack Tecnologico

```mermaid
flowchart LR
    M["Pixel 8 Pro (Master)"]
    S["Redmi Note 15 (Slave)"]
    FB["Firebase (Auth + Realtime DB + FCM)"]
    FN["Firebase Cloud Functions v2 + Quota Guard 90%"]
    LK["LiveKit Cloud (WebRTC Audio/Video)"]
    SMS["Rete Cellulare (Fallback SMS)"]

    M <-->|"Stato GPS / Batteria / Sessioni"| FB
    S <-->|"Telemetria GPS / Heartbeat / Stato"| FB
    M -->|"Comandi Protetti da Quota Guard"| FN
    S -->|"Trigger SOS (Corsia Riservata)"| FN
    FN -->|"FCM v1 High Priority"| FB
    FB -->|"Risveglio Immediato (Data Push)"| S
    FB -->|"Allarme SOS & Alert (Data Push)"| M
    M <-->|"Audio/Video Crittografato (DTLS-SRTP)"| LK
    S <-->|"Audio/Video Crittografato (DTLS-SRTP)"| LK
    S -.->|"Solo se manca Internet in SOS"| SMS
    SMS -.->|"Coordinate + Batteria"| M
```

### Stack Tecnologico Selezionato (Solo 2 Account Esterni)

| Componente | Tecnologia / Servizio | Motivazione |
| :--- | :--- | :--- |
| **App Android** | Kotlin, Jetpack Compose (Material 3), Coroutines/Flow, DataStore | Massima affidabilità per servizi in background, `FullScreenIntent`, `AudioManager`, widget e intent proprietari Xiaomi. Target: `minSdk 26`, `targetSdk 35`. |
| **Mappa (Master)** | **OpenStreetMap (OSMDroid)** | Gratuita, nessuna carta di credito, supporto nativo per marker live, cerchio di accuratezza GPS, poligoni/cerchi geofence e vista doppia Master + Slave durante SOS. |
| **Localizzazione & Attività** | `FusedLocationProviderClient`, `ActivityRecognitionClient`, `GeofencingClient` | Consumi ridotti su Redmi grazie al tracking adattivo e rilevazione automatica di movimento e zone sicure. |
| **Audio / Video Real-Time** | **LiveKit Android SDK** (piano Build gratuito) | WebRTC gestito con server STUN/TURN inclusi (funziona anche sotto NAT 4G/5G mobili), bassa latenza, controllo granulare di tracce audio/video unidirezionali o bidirezionali. |
| **Database & Push** | **Firebase Auth + Realtime Database + FCM (`HIGH` priority data-only)** | Sincronizzazione in tempo reale sotto il secondo e risveglio istantaneo dei dispositivi anche in Doze mode. |
| **Mini-Backend & Sicurezza** | **Firebase Cloud Functions v2 (piano Blaze)** | Unico ecosistema con Firebase (solo 2 account totali: Firebase + LiveKit). Firma i JWT LiveKit, invia FCM v1 e applica il **Quota Guard a 3 livelli**. |

---

## 3. Sistema di Protezione Soglia Gratuita a 3 Livelli (Quota Guard)

Poiché Firebase Cloud Functions richiede il piano **Blaze** (a consumo con carta associata, ma con ampia fascia gratuita mensile), EasyCom integra un **sistema di protezione a 3 livelli** pensato per mantenere il costo a **0 €/mese** ed evitare addebiti accidentali:

### Livello 1 — Contatore Mensile Istantaneo + Blocco Automatico al 90%
- Il backend mantiene in `/families/{familyId}/usage/{YYYY-MM}` un contatore aggiornato atomicamente ad ogni operazione per:
  - **Chiamate Cloud Functions** (soglia gratuita di riferimento: `2.000.000 / mese`).
  - **Traffico stimato Realtime Database** (soglia gratuita di riferimento: `10.000 MB / mese`, stimato per eccesso).
  - **Minuti audio/video LiveKit** (soglia gratuita di riferimento: `5.000 min / mese`).
- Quando **una qualsiasi risorsa raggiunge il 90%** della soglia mensile (e non è attivo un override per il mese corrente):
  1. Le funzioni ordinarie (*Risveglio*, *Ascolto silenzioso*, *Telecamera*, *Mappa Live*) vengono **bloccate automaticamente** (`QUOTA_90_BLOCKED`).
  2. Sul **Pixel 8 Pro (Master)** compare una finestra di avviso esplicita con due scelte:
     - **"Resta bloccato fino al 1° del mese"** (nessun rischio di spesa).
     - **"Sblocca e procedi comunque"** (imposta `overrideMonth = YYYY-MM` su Firebase solo dietro conferma esplicita del genitore).

### Livello 2 — Corsia Riservata per l'SOS del Bambino
- Il blocco al 90% **non ferma mai l'emergenza SOS** dello Slave: esiste una corsia riservata fino al **98%** delle soglie mensili.
- Se anche la rete dati mancasse o Firebase non rispondesse entro 5–6 secondi, entra in azione il **Fallback SMS**, totalmente indipendente da Firebase e LiveKit.

### Livello 3 — Paracadute Anti-Bug Lato Google
- **`maxInstances: 2`** su tutte le Cloud Functions v2 e **Rate-Limit a 20 richieste/minuto** per famiglia, per impedire loop accidentali.
- **Pulizia automatica Artifact Registry** (conservazione minima delle immagini Docker temporanee di deploy, evitando costi residui di storage).
- **Google Cloud Billing Budget Alert a 1 €** via email come ulteriore rete di sicurezza lato infrastruttura Google.

---

## 4. Modello Dati (Firebase Realtime Database)

Ogni coppia Master–Slave condivide un nodo isolato `/families/{familyId}/` protetto da Firebase Security Rules (accesso consentito solo a `masterUid` e `slaveUid` autenticati).

```json
{
  "families": {
    "fam_xxxxxxxx": {
      "config": {
        "masterPhones": ["+39333xxxxxxx", "+39347yyyyyyy"],
        "parentPinHash": "sha256_salted_hash",
        "batteryAlertThresholds": [15, 5],
        "watchdogMinutes": 15,
        "geofences": {
          "casa": { "name": "Casa", "lat": 45.0, "lon": 9.0, "radiusM": 120, "enabled": true },
          "scuola": { "name": "Scuola", "lat": 45.01, "lon": 9.02, "radiusM": 150, "enabled": true }
        }
      },
      "masterSecrets": {
        "parentPinHint": "4829"
      },
      "masters": {
        "uid_master_1": { "name": "Papà", "email": "papa@example.com", "phone": "+39333xxxxxxx", "isOwner": true },
        "uid_master_2": { "name": "Mamma", "email": "mamma@example.com", "phone": "+39347yyyyyyy", "isOwner": false }
      },
      "slaves": {
        "uid_slave_1": {
          "info": { "name": "Luca", "trackingMode": "ADAPTIVE" },
          "state": {
            "lat": 45.0102,
            "lon": 9.0205,
            "accuracyM": 14.5,
            "speedMps": 0.4,
            "locationTimestamp": 1796040000000,
            "batteryPct": 68,
            "isCharging": false,
            "gpsEnabled": true,
            "networkType": "5G",
            "lastHeartbeat": 1796040000000,
            "appPermissionsOk": true
          },
          "activeSession": {
            "type": "NONE",
            "roomId": "",
            "startedBy": "",
            "startedByName": "",
            "startedAt": 0,
            "masterTalking": false,
            "cameraEnabled": false,
            "cameraFacing": "BACK"
          }
        }
      },
      "masterState": {
        "uid_master_1": {
          "name": "Papà",
          "lat": 45.001,
          "lon": 9.005,
          "accuracyM": 8.0,
          "locationTimestamp": 1796040005000
        }
      },
      "usage": {
        "2026-11": {
          "functionCalls": 42,
          "dbDownloadKb": 1280,
          "livekitMinutes": 6,
          "overrideMonth": "",
          "rateWindowStart": 1796040000000,
          "rateWindowCount": 1
        }
      },
      "auditLog": {
        "evt_001": {
          "type": "LISTEN_SILENT",
          "actor": "MASTER",
          "timestamp": 1796039000000,
          "detail": "Ascolto silenzioso avviato"
        }
      }
    }
  }
}
```

---

## 5. Specifiche Tecniche delle Funzionalità

### 5.1 Tracking GPS Adattivo, Ultimo Punto Noto, Batteria e Zone Sicure

- **Servizio persistente sullo Slave:** `ForegroundService` con tipo `location` (e notifica discreta permanente obbligatoria su Android).
- **Strategia di aggiornamento adattiva (risparmio batteria + reattività):**
  - **Fermo:** aggiornamento ogni **4 minuti** (heartbeat + GPS).
  - **In movimento:** ogni **20 secondi**.
  - **Modalità Live** (quando il Master attiva il tracking live) oppure durante **SOS**: aggiornamento ad alta precisione ogni **8 secondi** (entro la finestra di 10 secondi richiesta).
- **Dashboard su Pixel 8 Pro (Master):**
  - Pin su mappa OpenStreetMap con **cerchio semitrasparente di precisione GPS** (es. ±45 m al chiuso dentro scuole o palestre).
  - **Ultimo punto noto e orario:** anche se lo Slave si spegne o perde rete, `slaveState` conserva l'ultima posizione valida con timestamp esatto e indicatore *"Aggiornato X min fa"*.
  - **Stato salute in tempo reale:** percentuale batteria + icona ricarica, stato Online/Offline, stato GPS attivo/spento, stato permessi dello Slave (`appPermissionsOk`).
- **Avvisi preventivi automatici al Master:**
  - Batteria Slave ≤ **15%** e ≤ **5%**.
  - GPS disattivato manualmente sul Redmi.
  - **Watchdog silenzio:** nessun heartbeat ricevuto da più di **15 minuti**.
  - **Zone Sicure (Geofencing):** notifica automatica all'ingresso o uscita da zone configurate (*Casa*, *Scuola*, *Sport*).

---

### 5.2 Suono di "Risveglio" (Master → Slave)

- Il Master invia il comando tramite Cloud Function `sendCommand(WAKE)` → FCM `HIGH` priority data message verso lo Slave.
- Lo Slave riceve il push anche in Doze mode e avvia il suono di risveglio:
  - Verifica/usa `ACCESS_NOTIFICATION_POLICY` per aggirare **Silenzioso**, **Vibrazione** e **Non Disturbare**.
  - Salva il livello corrente di `AudioManager.STREAM_ALARM`, lo imposta al **100%** e riproduce la suoneria di richiamo (ripristinando il volume precedente a fine squillo).
  - Lancia una notifica con `FullScreenIntent` (`USE_FULL_SCREEN_INTENT`) che accende lo schermo sopra la schermata di blocco mostrando: *"Richiesta di contatto dal genitore"* con pulsante di conferma.

---

### 5.3 Microfono Silenzioso e Telecamera (Master → Slave) — Strategia Ibrida

> [!IMPORTANT]
> **Vincolo assoluto sullo Slave:** all'apertura del microfono (o della fotocamera) da parte del Master, il telefono Slave **non deve emettere alcun suono, tono di connessione o vibrazione**.

- **Configurazione audio silenziosa:**
  - Canale di notifica dedicato (`silent_monitor_channel`) configurato esplicitamente con `setSound(null, null)`, `enableVibration(false)` e `enableLights(false)`.
  - Sessione LiveKit avviata con **sola pubblicazione audio dello Slave** (microfono Slave → Master) e **altoparlante dello Slave rigorosamente muto / nessuna sottoscrizione audio** finché il Master non attiva il tasto separato *"Parla al bambino"*.
- **Strategia ibrida per superare i blocchi Android 14/15 sul microfono in background:**
  - **Caso A — Schermo spento (telefono in tasca o nello zaino):** il push FCM `HIGH` avvia brevemente `SilentMonitorBridgeActivity` (sfondo nero, 0 suoni, 0 vibrazioni) tramite `FullScreenIntent` silenzioso per acquisire legalmente lo stato *foreground* e lanciare `SilentMonitorService` (`microphone|camera`).
  - **Caso B — Schermo acceso (il bambino sta usando il telefono):** avvia direttamente `SilentMonitorService` con notifica discreta e silenziosa senza interrompere lo schermo del bambino.
- **Limiti Android trasparenti (non aggirabili senza root):**
  - Da Android 12+, il **pallino verde di privacy** in alto a destra compare sempre quando microfono o fotocamera sono attivi.
  - L'apertura della **fotocamera a schermo bloccato** su HyperOS può essere limitata dal sistema finché lo schermo non si accende/sblocca.

```mermaid
sequenceDiagram
    autonumber
    participant M as Pixel 8 Pro (Master)
    participant FN as Cloud Functions + Quota Guard
    participant S as Redmi Note 15 (Slave)
    participant L as LiveKit WebRTC

    rect rgb(235, 245, 255)
        Note over M,L: Flusso A — Ascolto Silenzioso (Master verso Slave)
        M->>FN: sendCommand(LISTEN_SILENT)
        FN->>FN: Controllo Quota 90%
        alt Sotto 90% oppure Override attivo
            FN->>S: FCM High Priority Data Push + Token JWT
            alt Schermo spento
                S->>S: SilentMonitorBridgeActivity silenziosa (0 suoni, 0 vibrazione)
            else Schermo acceso
                S->>S: SilentMonitorService diretto (0 suoni, 0 vibrazione)
            end
            S->>L: Invio solo Microfono (altoparlante Slave muto)
            M->>L: Ricezione audio ambiente (tasto Parla disattivato di default)
        else Quota >= 90%
            FN-->>M: QUOTA_90_BLOCKED (Dialog Resta bloccato / Sblocca)
        end
    end

    rect rgb(255, 238, 238)
        Note over M,L: Flusso B — Emergenza SOS (Slave verso Master)
        S->>S: Pressione prolungata 2s (o countdown 3s) su Tasto SOS
        S->>FN: triggerSos() - Corsia Riservata fino al 98%
        alt Rete Internet disponibile
            FN->>M: FCM High Priority SOS + Token JWT
            M->>M: Sirena STREAM_ALARM al 100% (bypass DND) + FullScreenIntent
            S->>L: Audio bidirezionale vivavoce + GPS ogni 8s
            M->>L: Audio bidirezionale vivavoce + GPS reciproco ogni 8s
        else Rete assente / timeout 5.5s
            S->>M: SMS automatico con link Google Maps + % batteria
        end
    end
```

---

### 5.4 Pulsante SOS (Slave → Master), Scorciatoie Esterne e Fallback SMS

- **Accessibilità immediata sullo Slave:**
  - **Pulsante SOS gigante** al centro della schermata principale dell'app.
  - **Widget gigante sulla Home** (`SosWidgetProvider`) posizionabile sulla prima schermata del Redmi.
  - **Quick Settings Tile** (`SosQuickTileService`) nella tendina delle notifiche di sistema.
- **Protezione anti-falso allarme:**
  - In-app: **pressione prolungata di 2 secondi** con anello di avanzamento.
  - Da Widget / Tile: schermata rapida con **conto alla rovescia di 3 secondi**, tasto gigante *"ANNULLA"* e *"INVIA SUBITO"*.
- **Azioni scatenate all'invio dell'SOS:**
  1. Sul **Master (Pixel 8 Pro)** parte immediatamente la sirena su `STREAM_ALARM` bypassando Silenzioso/DND con schermata SOS a tutto schermo.
  2. Si apre automaticamente il **canale audio bidirezionale WebRTC in vivavoce**.
  3. **GPS reciproco ad alta frequenza (ogni 8s)** su entrambi i telefoni.
- **Fallback automatico via SMS:**
  - Se `triggerSos()` non riceve conferma entro **5,5 secondi**, lo Slave invia automaticamente un **SMS** al numero del Master con link Google Maps (`https://maps.google.com/?q=LAT,LON`), orario e batteria residua.

---

### 5.5 Schermata Help e Diagnostica Integrata (Protetta da PIN Genitore)

La schermata **Help & Configurazione Sicura** è accessibile sullo Slave solo inserendo il **PIN genitore** ed è divisa in 4 sezioni operative:

1. **Checklist a Semaforo Permessi Android (🟢 / 🔴) con apertura diretta:**
   - Posizione *"Consenti sempre"* (Background Location)
   - Microfono e Fotocamera
   - Accesso a *Non Disturbare* (`ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`)
   - Notifiche e `FullScreenIntent` (`ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`)
   - Esclusione ottimizzazione batteria Android (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
   - Invio SMS (per fallback offline)
   - Riconoscimento attività fisica (per tracking adattivo)

2. **Sezione Dedicata Xiaomi / Redmi (HyperOS) con Link Rapidi:**
   Ogni voce spiega il perché dell'impostazione e offre un **pulsante diretto** (con **fallback automatico alle Info App** se HyperOS sposta l'Activity interna):
   - **Avvio automatico in background (Autostart):** `com.miui.securitycenter` / `AutoStartManagementActivity`.
   - **Risparmio batteria → "Nessuna restrizione":** `com.miui.powerkeeper` / `HiddenAppsConfigActivity`.
   - **Permessi speciali Xiaomi (*Altre autorizzazioni*):** `PermissionsEditorActivity` per *"Mostra finestre pop-up durante l'esecuzione in background"* e *"Mostra sulla schermata di blocco"*.
   - **Lucchetto nelle App Recenti (guida visiva passo-passo):** istruzioni chiare per bloccare EasyCom con il lucchetto così *"Pulisci tutto"* non chiude il servizio.

3. **Guida Rapida Google Family Link:**
   - Istruzioni passo-passo per il genitore: **Family Link su Pixel 8 Pro** → dispositivo Redmi Note 15 → *Controlli dispositivo* → abilitare temporaneamente **App da origini sconosciute** → installare/aggiornare APK → disattivare nuovamente l'opzione.

4. **Test Diagnostico Completo ("Verifica tutto ora"):**
   - Verifica istantanea dello stato permessi, ultimo fix GPS, batteria e test connettività Firebase.

---

## 6. Sicurezza, Privacy e Protezione Anti-Manomissione

- **Associazione sicura Master–Slave:** pairing iniziale tramite **QR Code o codice monouso a 6 cifre** con scadenza a 5 minuti.
- **PIN Genitore sullo Slave:** salva solo l'hash SHA-256 con salt; impedisce al minore di aprire le impostazioni o spegnere il servizio.
- **Nessuna chiave sensibile nell'APK:** i segreti di LiveKit risiedono esclusivamente nei Firebase Secrets delle Cloud Functions.
- **Cifratura end-to-transport:** HTTPS/TLS per database/API e DTLS-SRTP nativo WebRTC per i flussi audio/video.
- **Cronologia trasparente (`auditLog`):** registrazione automatica di attivazioni SOS, suoni di risveglio, ascolti e aperture fotocamera.

---

## 7. Architettura Implementata nel Repository

- `backend/` — Configurazione Firebase, Security Rules Realtime Database e Cloud Functions v2 (TypeScript) con **Quota Guard al 90%**, corsia riservata SOS e test automatici.
- `android/` — Progetto nativo Kotlin + Jetpack Compose (`com.easycom.app`) completo di tutti i moduli Master, Slave, OSMDroid, LiveKit WebRTC, Foreground Services, Strategia Ibrida silenziosa, Widget/Tile SOS, Fallback SMS e Help HyperOS.
- `SETUP_FIREBASE_LIVEKIT.md` — Guida passo-passo per neofiti su come creare i 2 account gratuiti (Firebase + LiveKit), impostare Budget Alert 1 € + pulizia Artifact Registry, fare il deploy del backend e installare l'APK sui due telefoni.
