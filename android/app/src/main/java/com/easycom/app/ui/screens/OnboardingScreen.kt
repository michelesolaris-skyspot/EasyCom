package com.easycom.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.easycom.app.EasyComApp
import com.easycom.app.data.AppRole
import com.easycom.app.data.FirebaseConfigChecker
import com.easycom.app.data.PinSecurity
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    onSetupComplete: (AppRole) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as EasyComApp
    val scope = rememberCoroutineScope()
    val firebaseReady = remember { FirebaseConfigChecker.isConfigured(context) }

    var selectedRole by remember { mutableStateOf<AppRole?>(null) }

    // Stato autenticazione Master (Email + Password)
    var isCreateAccount by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var masterAuthenticated by remember {
        mutableStateOf(!app.repository.currentUserEmail().isNullOrBlank())
    }
    var masterActionMode by remember { mutableStateOf("CREATE") } // "CREATE" oppure "JOIN"

    // Dati Master nuova famiglia / 2° genitore
    var masterName by remember { mutableStateOf("") }
    var masterPhone by remember { mutableStateOf("+39") }
    var parentPin by remember { mutableStateOf("") }
    var masterInviteCode by remember { mutableStateOf("") }

    // Dati Slave
    var slavePairingCode by remember { mutableStateOf("") }
    var slaveNameOverride by remember { mutableStateOf("") }

    var loading by remember { mutableStateOf(false) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "EasyCom — Configurazione Iniziale",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Scegli il ruolo di questo telefono. Supporta più genitori (Master) e più protetti (Slave).",
                style = MaterialTheme.typography.bodyMedium
            )

            if (!firebaseReady) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            text = "Firebase non ancora collegato",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE65100)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Sostituisci android/app/google-services.json seguendo SETUP_FIREBASE_LIVEKIT.md.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        selectedRole = AppRole.MASTER
                        errorMsg = null
                        infoMsg = null
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("MASTER (Genitore)")
                }
                OutlinedButton(
                    onClick = {
                        selectedRole = AppRole.SLAVE
                        errorMsg = null
                        infoMsg = null
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ChildCare, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("SLAVE (Protetto)")
                }
            }

            if (selectedRole == AppRole.MASTER) {
                if (!masterAuthenticated) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Email, contentDescription = null)
                                Text(
                                    text = "Account Genitore (Email + Password)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Ogni Master usa la propria email: se cambi telefono o dimentichi password/PIN recuperi tutta la famiglia e i codici.",
                                style = MaterialTheme.typography.bodySmall
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { isCreateAccount = false; errorMsg = null },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (!isCreateAccount) "● Accedi" else "Accedi")
                                }
                                OutlinedButton(
                                    onClick = { isCreateAccount = true; errorMsg = null },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isCreateAccount) "● Crea Account" else "Crea Account")
                                }
                            }

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email del genitore") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password (min. 6 caratteri)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            Button(
                                enabled = !loading,
                                onClick = {
                                    if (email.trim().isEmpty() || password.length < 6) {
                                        errorMsg = "Inserisci un'email valida e una password di almeno 6 caratteri."
                                        return@Button
                                    }
                                    loading = true
                                    errorMsg = null
                                    infoMsg = null
                                    scope.launch {
                                        runCatching {
                                            if (isCreateAccount) {
                                                app.repository.signUpMasterWithEmail(email, password)
                                            } else {
                                                app.repository.signInMasterWithEmail(email, password)
                                            }
                                            val recovery = app.repository.getMyFamily()
                                            if (recovery.hasFamily) {
                                                app.prefs.saveMasterSetup(
                                                    familyId = recovery.familyId,
                                                    deviceName = recovery.masterName,
                                                    parentPinHash = recovery.parentPinHash,
                                                    parentPinHint = recovery.parentPinHint,
                                                    masterPhoneNumber = recovery.masterPhone
                                                )
                                                app.repository.registerFcmToken(recovery.familyId, AppRole.MASTER)
                                                onSetupComplete(AppRole.MASTER)
                                            } else {
                                                masterAuthenticated = true
                                            }
                                        }.onFailure { err ->
                                            errorMsg = err.localizedMessage ?: "Errore autenticazione Master"
                                        }
                                        loading = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (loading) {
                                    CircularProgressIndicator(Modifier.size(20.dp))
                                } else {
                                    Text(if (isCreateAccount) "REGISTRA EMAIL E CONTINUA" else "ACCEDI E RECUPERA FAMIGLIA")
                                }
                            }

                            TextButton(
                                onClick = {
                                    if (email.trim().isEmpty()) {
                                        errorMsg = "Scrivi prima la tua email per ricevere il link di recupero."
                                        return@TextButton
                                    }
                                    scope.launch {
                                        runCatching {
                                            app.repository.sendPasswordResetEmail(email)
                                        }.onSuccess {
                                            errorMsg = null
                                            infoMsg = "Email di recupero password inviata a ${email.trim()} (controlla anche Spam)."
                                        }.onFailure { err ->
                                            errorMsg = err.localizedMessage ?: "Impossibile inviare email di recupero"
                                        }
                                    }
                                }
                            ) {
                                Text("Password dimenticata? Invia email di recupero")
                            }
                        }
                    }
                } else {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Accesso eseguito: ${app.repository.currentUserEmail().orEmpty()}",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2E7D32)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { masterActionMode = "CREATE"; errorMsg = null },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (masterActionMode == "CREATE") "● Nuova Famiglia" else "Nuova Famiglia")
                                }
                                OutlinedButton(
                                    onClick = { masterActionMode = "JOIN"; errorMsg = null },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (masterActionMode == "JOIN") "● 2° Genitore" else "2° Genitore")
                                }
                            }

                            OutlinedTextField(
                                value = masterName,
                                onValueChange = { masterName = it },
                                label = { Text("Il tuo nome (es. Papà, Mamma)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = masterPhone,
                                onValueChange = { masterPhone = it },
                                label = { Text("Tuo numero telefono (per SMS fallback)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            if (masterActionMode == "CREATE") {
                                OutlinedTextField(
                                    value = parentPin,
                                    onValueChange = { parentPin = it.filter(Char::isDigit).take(8) },
                                    label = { Text("PIN Genitore Slave (4-8 cifre)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Button(
                                    enabled = !loading,
                                    onClick = {
                                        if (!PinSecurity.isValidPinFormat(parentPin)) {
                                            errorMsg = "Inserisci un PIN numerico tra 4 e 8 cifre."
                                            return@Button
                                        }
                                        loading = true
                                        errorMsg = null
                                        scope.launch {
                                            runCatching {
                                                val pinHash = PinSecurity.hashPin(parentPin)
                                                val res = app.repository.createFamily(
                                                    masterName = masterName.ifBlank { "Genitore" },
                                                    masterPhone = masterPhone.trim(),
                                                    parentPinHash = pinHash,
                                                    parentPinPlain = parentPin
                                                )
                                                app.prefs.saveMasterSetup(
                                                    familyId = res.familyId,
                                                    deviceName = res.masterName,
                                                    parentPinHash = res.parentPinHash,
                                                    parentPinHint = res.parentPinHint,
                                                    masterPhoneNumber = res.masterPhone
                                                )
                                                app.repository.registerFcmToken(res.familyId, AppRole.MASTER)
                                            }.onSuccess {
                                                onSetupComplete(AppRole.MASTER)
                                            }.onFailure { err ->
                                                errorMsg = err.localizedMessage ?: "Errore creazione famiglia"
                                            }
                                            loading = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (loading) CircularProgressIndicator(Modifier.size(20.dp))
                                    else Text("CREA FAMIGLIA E APRI DASHBOARD")
                                }
                            } else {
                                OutlinedTextField(
                                    value = masterInviteCode,
                                    onValueChange = { masterInviteCode = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Codice invito a 6 cifre dal 1° Genitore") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Button(
                                    enabled = !loading,
                                    onClick = {
                                        if (masterInviteCode.length != 6) {
                                            errorMsg = "Inserisci il codice invito a 6 cifre."
                                            return@Button
                                        }
                                        loading = true
                                        errorMsg = null
                                        scope.launch {
                                            runCatching {
                                                val res = app.repository.joinWithPairingCode(
                                                    pairingCode = masterInviteCode,
                                                    deviceName = masterName,
                                                    phone = masterPhone,
                                                    requireAnonymousIfUnauthenticated = false
                                                )
                                                app.prefs.saveMasterSetup(
                                                    familyId = res.familyId,
                                                    deviceName = res.deviceName,
                                                    parentPinHash = res.parentPinHash,
                                                    parentPinHint = res.parentPinHint,
                                                    masterPhoneNumber = res.masterPhone
                                                )
                                                app.repository.registerFcmToken(res.familyId, AppRole.MASTER)
                                            }.onSuccess {
                                                onSetupComplete(AppRole.MASTER)
                                            }.onFailure { err ->
                                                errorMsg = err.localizedMessage ?: "Errore ingresso come 2° Master"
                                            }
                                            loading = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (loading) CircularProgressIndicator(Modifier.size(20.dp))
                                    else Text("UNISCITI ALLA FAMIGLIA")
                                }
                            }

                            TextButton(
                                onClick = {
                                    app.repository.signOut()
                                    masterAuthenticated = false
                                }
                            ) {
                                Text("Cambia email")
                            }
                        }
                    }
                }
            }

            if (selectedRole == AppRole.SLAVE) {
                Card(Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Configurazione Telefono SLAVE (Redmi Note 15)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Sul telefono Master vai nella scheda 'Famiglia' e tocca '+ Aggiungi Protetto (Slave)' per ottenere il codice a 6 cifre.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = slavePairingCode,
                            onValueChange = { slavePairingCode = it.filter(Char::isDigit).take(6) },
                            label = { Text("Codice a 6 cifre generato dal Master") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = slaveNameOverride,
                            onValueChange = { slaveNameOverride = it },
                            label = { Text("Nome dispositivo (facoltativo, es. Luca)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Button(
                            enabled = !loading,
                            onClick = {
                                if (slavePairingCode.length != 6) {
                                    errorMsg = "Inserisci il codice a 6 cifre generato sul Master."
                                    return@Button
                                }
                                loading = true
                                errorMsg = null
                                scope.launch {
                                    runCatching {
                                        val joined = app.repository.joinWithPairingCode(
                                            pairingCode = slavePairingCode,
                                            deviceName = slaveNameOverride,
                                            phone = "",
                                            requireAnonymousIfUnauthenticated = true
                                        )
                                        app.prefs.saveSlaveSetup(
                                            familyId = joined.familyId,
                                            slaveUid = joined.slaveUid,
                                            deviceName = joined.deviceName,
                                            parentPinHash = joined.parentPinHash,
                                            masterPhones = joined.masterPhones
                                        )
                                        app.repository.registerFcmToken(joined.familyId, AppRole.SLAVE)
                                    }.onSuccess {
                                        onSetupComplete(AppRole.SLAVE)
                                    }.onFailure { err ->
                                        errorMsg = err.localizedMessage ?: "Errore associazione Slave"
                                    }
                                    loading = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (loading) {
                                CircularProgressIndicator(Modifier.size(20.dp))
                            } else {
                                Text("ASSOCIA E CONFIGURA PERMESSI")
                            }
                        }
                    }
                }
            }

            if (infoMsg != null) {
                Text(
                    text = infoMsg.orEmpty(),
                    color = Color(0xFF2E7D32),
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (errorMsg != null) {
                Text(
                    text = errorMsg.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
