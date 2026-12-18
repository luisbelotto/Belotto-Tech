package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CompanyProfile
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.data.cloud.CloudSessionState
import com.example.data.cloud.WorkspaceJoinRequest
import com.example.ui.viewmodel.MainViewModel
import com.example.util.AppAuthMode
import com.example.util.AppSecurityManager
import com.example.util.BiometricAvailability
import com.example.util.DriveAuthOutcome
import com.example.util.GoogleDriveBackupHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    companyProfile: CompanyProfile,
    viewModel: MainViewModel,
    isAdmin: Boolean = true,
    cloudSessionState: CloudSessionState? = null,
    pendingJoinRequests: List<WorkspaceJoinRequest> = emptyList(),
    onSaveProfile: (CompanyProfile) -> Unit,
    onLockNow: () -> Unit = {}
) {
    val context = LocalContext.current

    var companyName by remember(companyProfile) { mutableStateOf(companyProfile.companyName) }
    var document by remember(companyProfile) { mutableStateOf(companyProfile.document) }
    var phone by remember(companyProfile) { mutableStateOf(companyProfile.phone) }
    var email by remember(companyProfile) { mutableStateOf(companyProfile.email) }
    var address by remember(companyProfile) { mutableStateOf(companyProfile.address) }
    var technicianName by remember(companyProfile) { mutableStateOf(companyProfile.technicianName) }
    var defaultRate by remember(companyProfile) { mutableStateOf(companyProfile.defaultHourlyRate.toString()) }
    var pixKey by remember(companyProfile) { mutableStateOf(companyProfile.pixKey) }
    var pixKeyType by remember(companyProfile) { mutableStateOf(companyProfile.pixKeyType) }
    var bankInfo by remember(companyProfile) { mutableStateOf(companyProfile.bankInfo) }
    var invoiceNotes by remember(companyProfile) { mutableStateOf(companyProfile.invoiceNotes) }
    var website by remember(companyProfile) {
        mutableStateOf(
            companyProfile.website.trim()
                .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                .ifBlank { "www.belottoinfo.com.br" }
        )
    }

    var isBackingUp by remember { mutableStateOf(false) }
    var isSyncingDrive by remember { mutableStateOf(false) }
    var pendingDriveUploadPath by remember { mutableStateOf<String?>(null) }
    val driveStatus by viewModel.driveBackupStatus.collectAsStateWithLifecycle()

    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val targetPath = pendingDriveUploadPath
        pendingDriveUploadPath = null
        viewModel.completeGoogleDriveConsentAndUpload(
            uiContext = context,
            consentData = activityResult.data,
            resultCode = activityResult.resultCode,
            pendingFilePath = targetPath
        ) { _, msg ->
            isSyncingDrive = false
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configurações", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Team Cloud Sync & Permissions Card
            if (cloudSessionState is CloudSessionState.Ready) {
                TeamManagementSettingsCard(
                    readyState = cloudSessionState,
                    currentUserUid = viewModel.currentUserId,
                    currentUserEmail = viewModel.currentUserEmail,
                    pendingRequests = pendingJoinRequests,
                    onCopyInviteCode = {
                        Toast.makeText(context, "Código copiado!", Toast.LENGTH_SHORT).show()
                    },
                    onRegenerateInviteCode = {
                        viewModel.regenerateInviteCode { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onApproveRequest = { req ->
                        viewModel.approveJoinRequest(req) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onRejectRequest = { requesterUid ->
                        viewModel.rejectJoinRequest(requesterUid) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onChangeMemberRole = { targetUid, role ->
                        viewModel.updateMemberRole(targetUid, role) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRemoveMember = { targetUid ->
                        viewModel.removeTeamMember(targetUid) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSignOut = {
                        viewModel.signOutCloud(context)
                    }
                )
            }

            // Logo Branding Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo_belotto_horizontal),
                        contentDescription = "Belotto Informática",
                        modifier = Modifier
                            .height(56.dp)
                            .widthIn(max = 280.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isAdmin) {
                            "Identidade Visual Oficial Configurada"
                        } else {
                            "Identidade Visual Protegida • Alteração exclusiva do Administrador"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isAdmin) BelottoBluePrimary else Color(0xFF64748B)
                    )
                }
            }

            // Security / App Lock Card
            val securityConfig by AppSecurityManager.configFlow(context)
                .collectAsStateWithLifecycle(initialValue = AppSecurityManager.loadConfig(context))
            val biometricAvailability = remember(context) {
                AppSecurityManager.checkBiometricAvailability(context)
            }
            val canUseBiometrics = biometricAvailability == BiometricAvailability.AVAILABLE ||
                AppSecurityManager.canUseDeviceCredentialOrBiometric(context)
            var showPasswordSetupDialog by remember { mutableStateOf(false) }
            var pendingEnableAfterPassword by remember { mutableStateOf(false) }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_app_security_settings"),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, if (securityConfig.isLockEnabled) Color(0xFFBAE6FD) else Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = BelottoBluePrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Segurança ao Abrir o Aplicativo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1E293B)
                                )
                                Text(
                                    text = if (securityConfig.isLockEnabled) {
                                        "Ativo • ${securityConfig.authMode.label}"
                                    } else {
                                        "Desativado"
                                    },
                                    fontSize = 12.sp,
                                    color = if (securityConfig.isLockEnabled) Color(0xFF059669) else Color(0xFF64748B)
                                )
                            }
                        }
                        Switch(
                            checked = securityConfig.isLockEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    val needsPassword = securityConfig.authMode != AppAuthMode.BIOMETRIC_ONLY &&
                                        !securityConfig.hasPasswordConfigured
                                    if (needsPassword) {
                                        pendingEnableAfterPassword = true
                                        showPasswordSetupDialog = true
                                    } else if (securityConfig.authMode == AppAuthMode.BIOMETRIC_ONLY && !canUseBiometrics) {
                                        Toast.makeText(
                                            context,
                                            "Biometria indisponível. Defina uma senha para ativar o bloqueio.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        pendingEnableAfterPassword = true
                                        showPasswordSetupDialog = true
                                    } else {
                                        AppSecurityManager.updateSecuritySettings(
                                            context = context,
                                            isLockEnabled = true,
                                            authMode = securityConfig.authMode,
                                            lockOnBackground = securityConfig.lockOnBackground
                                        )
                                        Toast.makeText(context, "Bloqueio de segurança ativado!", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    AppSecurityManager.updateSecuritySettings(
                                        context = context,
                                        isLockEnabled = false,
                                        authMode = securityConfig.authMode,
                                        lockOnBackground = securityConfig.lockOnBackground
                                    )
                                    Toast.makeText(context, "Bloqueio de segurança desativado.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("switch_app_security_enabled")
                        )
                    }

                    Text(
                        text = "Proteja seus clientes, orçamentos, vendas e relatórios financeiros exigindo senha ou biometria ao abrir o aplicativo.",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )

                    Text("Modo de Desbloqueio", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppAuthMode.values().forEach { mode ->
                            val enabledOption = mode == AppAuthMode.PASSWORD_ONLY || canUseBiometrics
                            FilterChip(
                                selected = securityConfig.authMode == mode,
                                enabled = enabledOption,
                                onClick = {
                                    if (mode != AppAuthMode.BIOMETRIC_ONLY && !securityConfig.hasPasswordConfigured) {
                                        AppSecurityManager.updateSecuritySettings(
                                            context = context,
                                            isLockEnabled = securityConfig.isLockEnabled,
                                            authMode = mode,
                                            lockOnBackground = securityConfig.lockOnBackground
                                        )
                                        pendingEnableAfterPassword = securityConfig.isLockEnabled
                                        showPasswordSetupDialog = true
                                    } else {
                                        AppSecurityManager.updateSecuritySettings(
                                            context = context,
                                            isLockEnabled = securityConfig.isLockEnabled,
                                            authMode = mode,
                                            lockOnBackground = securityConfig.lockOnBackground
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = when (mode) {
                                            AppAuthMode.PASSWORD_ONLY -> "Senha"
                                            AppAuthMode.BIOMETRIC_ONLY -> "Biometria"
                                            AppAuthMode.BIOMETRIC_OR_PASSWORD -> "Biom. + Senha"
                                        },
                                        fontSize = 11.sp
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chip_auth_mode_${mode.name}")
                            )
                        }
                    }

                    Text(
                        text = when (biometricAvailability) {
                            BiometricAvailability.AVAILABLE -> "Leitor biométrico disponível neste dispositivo."
                            BiometricAvailability.NONE_ENROLLED -> "Nenhuma biometria cadastrada no aparelho."
                            else -> "Hardware biométrico não detectado neste aparelho."
                        },
                        fontSize = 11.sp,
                        color = if (biometricAvailability == BiometricAvailability.AVAILABLE) Color(0xFF059669) else Color(0xFF64748B)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bloquear ao sair do app (após 1 min em segundo plano)",
                            fontSize = 12.sp,
                            color = Color(0xFF334155),
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = securityConfig.lockOnBackground,
                            enabled = securityConfig.isLockEnabled,
                            onCheckedChange = { checked ->
                                AppSecurityManager.updateSecuritySettings(
                                    context = context,
                                    isLockEnabled = securityConfig.isLockEnabled,
                                    authMode = securityConfig.authMode,
                                    lockOnBackground = checked
                                )
                            },
                            modifier = Modifier.testTag("switch_lock_on_background")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pendingEnableAfterPassword = false
                                showPasswordSetupDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("button_configure_app_password"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (securityConfig.hasPasswordConfigured) "Alterar Senha" else "Definir Senha", fontSize = 12.sp)
                        }

                        if (securityConfig.isLockEnabled) {
                            Button(
                                onClick = onLockNow,
                                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("button_lock_app_now"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bloquear Agora", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (showPasswordSetupDialog) {
                var pwd by remember { mutableStateOf("") }
                var confirmPwd by remember { mutableStateOf("") }
                var errorPwd by remember { mutableStateOf<String?>(null) }

                AlertDialog(
                    onDismissRequest = {
                        showPasswordSetupDialog = false
                        pendingEnableAfterPassword = false
                    },
                    title = {
                        Text(
                            text = if (securityConfig.hasPasswordConfigured) "Alterar Senha de Acesso" else "Definir Senha de Acesso",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Informe uma senha com pelo menos 4 caracteres para proteger o acesso ao aplicativo.",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                            OutlinedTextField(
                                value = pwd,
                                onValueChange = {
                                    pwd = it
                                    errorPwd = null
                                },
                                label = { Text("Nova Senha") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_setup_password")
                            )
                            OutlinedTextField(
                                value = confirmPwd,
                                onValueChange = {
                                    confirmPwd = it
                                    errorPwd = null
                                },
                                label = { Text("Confirmar Senha") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_confirm_password")
                            )
                            if (!errorPwd.isNullOrBlank()) {
                                Text(errorPwd ?: "", fontSize = 12.sp, color = Color(0xFFDC2626))
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (pwd.length < 4) {
                                    errorPwd = "A senha deve ter ao menos 4 caracteres."
                                    return@Button
                                }
                                if (pwd != confirmPwd) {
                                    errorPwd = "As senhas não coincidem."
                                    return@Button
                                }
                                val ok = AppSecurityManager.setPassword(context, pwd)
                                if (ok) {
                                    val nextMode = if (securityConfig.authMode == AppAuthMode.BIOMETRIC_ONLY && !canUseBiometrics) {
                                        AppAuthMode.PASSWORD_ONLY
                                    } else {
                                        securityConfig.authMode
                                    }
                                    AppSecurityManager.updateSecuritySettings(
                                        context = context,
                                        isLockEnabled = if (pendingEnableAfterPassword) true else securityConfig.isLockEnabled,
                                        authMode = nextMode,
                                        lockOnBackground = securityConfig.lockOnBackground
                                    )
                                    Toast.makeText(context, "Senha salva com sucesso!", Toast.LENGTH_SHORT).show()
                                    showPasswordSetupDialog = false
                                    pendingEnableAfterPassword = false
                                } else {
                                    errorPwd = "Não foi possível salvar a senha."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                            modifier = Modifier.testTag("button_save_app_password")
                        ) {
                            Text("Salvar Senha")
                        }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = {
                            showPasswordSetupDialog = false
                            pendingEnableAfterPassword = false
                        }) {
                            Text("Cancelar")
                        }
                    }
                )
            }

            // Backup & Restore Section (Admin only)
            if (isAdmin) {
            var showRestoreConfirmDialog by remember { mutableStateOf<String?>(null) }
            var backupFilesList by remember { mutableStateOf(viewModel.getLocalBackupFiles()) }

            val filePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val jsonString = stream.bufferedReader().use { it.readText() }
                            showRestoreConfirmDialog = jsonString
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Erro ao ler arquivo: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Share, contentDescription = null, tint = BelottoBluePrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Backup & Restauração (JSON)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E293B)
                            )
                        }
                    }

                    Text(
                        text = "Backup automático configurado diariamente às 20:00 com notificações em tempo real. Você também pode exportar manualmente ou restaurar backups anteriores a qualquer momento.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF64748B)
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // Buttons: Create Backup & Restore from file
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                isBackingUp = true
                                viewModel.executeManualBackup(uiContext = context) { result ->
                                    isBackingUp = false
                                    backupFilesList = viewModel.getLocalBackupFiles()
                                    if (!result.localSuccess) {
                                        Toast.makeText(context, "Erro ao gerar backup: ${result.localFilePath}", Toast.LENGTH_LONG).show()
                                    } else if (result.driveSuccess) {
                                        Toast.makeText(
                                            context,
                                            "Backup salvo e cópia enviada ao Drive (${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME})!",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else if (result.driveNeedsConsentIntent != null) {
                                        pendingDriveUploadPath = result.localFilePath
                                        isSyncingDrive = true
                                        Toast.makeText(
                                            context,
                                            "Backup local salvo! Autorize o Google Drive para enviar a cópia.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        driveConsentLauncher.launch(
                                            IntentSenderRequest.Builder(result.driveNeedsConsentIntent.intentSender).build()
                                        )
                                    } else if (result.driveAttempted && result.driveMessage.isNotBlank()) {
                                        Toast.makeText(
                                            context,
                                            "Backup local salvo! Google Drive: ${result.driveMessage}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        Toast.makeText(context, "Backup JSON realizado com sucesso!", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("button_trigger_backup"),
                            colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                            shape = RoundedCornerShape(10.dp),
                            enabled = !isBackingUp
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBackingUp) "Gerando..." else "Fazer Backup", fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                filePickerLauncher.launch("*/*")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("button_restore_backup"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar Arquivo", fontSize = 13.sp)
                        }
                    }

                    // Google Drive Backup Integration Card
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_google_drive_backup"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (driveStatus.isConnected) Color(0xFFF0FDF4) else Color(0xFFF8FAFC)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (driveStatus.isConnected) Color(0xFFBBF7D0) else Color(0xFFE2E8F0)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AccountCircle,
                                        contentDescription = null,
                                        tint = if (driveStatus.isConnected) Color(0xFF15803D) else BelottoBluePrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "Cópia no Google Drive",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = Color(0xFF0F172A)
                                        )
                                        Text(
                                            text = "Pasta: ${driveStatus.folderName}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = BelottoBluePrimary
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (driveStatus.isConnected) Color(0xFFDCFCE7) else Color(0xFFE2E8F0)
                                ) {
                                    Text(
                                        text = if (driveStatus.isConnected) "Conectado" else "Desconectado",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (driveStatus.isConnected) Color(0xFF166534) else Color(0xFF475569),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (driveStatus.isConnected && driveStatus.connectedEmail.isNotBlank()) {
                                Text(
                                    text = "Conta: ${driveStatus.connectedEmail}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF334155)
                                )
                            }

                            if (driveStatus.lastSyncTimestamp > 0L) {
                                val syncDateStr = java.text.SimpleDateFormat(
                                    "dd/MM/yyyy HH:mm",
                                    java.util.Locale("pt", "BR")
                                ).format(java.util.Date(driveStatus.lastSyncTimestamp))
                                Text(
                                    text = "Última cópia no Drive: ${driveStatus.lastSyncedFileName.ifBlank { "backup.json" }} ($syncDateStr)",
                                    fontSize = 11.sp,
                                    color = Color(0xFF15803D)
                                )
                            }

                            if (driveStatus.lastError.isNotBlank()) {
                                Text(
                                    text = driveStatus.lastError,
                                    fontSize = 11.sp,
                                    color = Color(0xFFB45309)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Enviar cópia automática ao fazer backup",
                                    fontSize = 12.sp,
                                    color = Color(0xFF334155),
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = driveStatus.isEnabled,
                                    onCheckedChange = { viewModel.setDriveBackupEnabled(it) },
                                    modifier = Modifier.testTag("switch_drive_backup")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!driveStatus.isConnected) {
                                    Button(
                                        onClick = {
                                            isSyncingDrive = true
                                            viewModel.connectGoogleDrive(uiContext = context) { outcome ->
                                                when (outcome) {
                                                    is DriveAuthOutcome.Authorized -> {
                                                        isSyncingDrive = false
                                                        Toast.makeText(
                                                            context,
                                                            "Google Drive conectado! Pasta: ${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME}.",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    }
                                                    is DriveAuthOutcome.NeedsUserConsent -> {
                                                        pendingDriveUploadPath = null
                                                        driveConsentLauncher.launch(
                                                            IntentSenderRequest.Builder(outcome.pendingIntent.intentSender).build()
                                                        )
                                                    }
                                                    is DriveAuthOutcome.Error -> {
                                                        isSyncingDrive = false
                                                        Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            }
                                        },
                                        enabled = !isSyncingDrive,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E)),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("button_connect_google_drive")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isSyncingDrive) "Conectando..." else "Conectar Google Drive", fontSize = 12.sp)
                                    }
                                } else {
                                    if (backupFilesList.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                val latestFile = backupFilesList.first()
                                                isSyncingDrive = true
                                                viewModel.uploadFileToDrive(uiContext = context, file = latestFile) { outcome ->
                                                    if (outcome.needsConsentIntent != null) {
                                                        pendingDriveUploadPath = latestFile.absolutePath
                                                        driveConsentLauncher.launch(
                                                            IntentSenderRequest.Builder(outcome.needsConsentIntent.intentSender).build()
                                                        )
                                                    } else {
                                                        isSyncingDrive = false
                                                        Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            },
                                            enabled = !isSyncingDrive,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isSyncingDrive) "Enviando..." else "Enviar Último", fontSize = 12.sp)
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            viewModel.disconnectGoogleDrive()
                                            Toast.makeText(context, "Google Drive desconectado.", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Text("Desconectar", fontSize = 12.sp, color = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }

                    // Google Drive notas_clientes Mapping Card
                    var driveNotesConfig by remember { mutableStateOf(com.example.util.GoogleDriveNotesHelper.getConfig(context)) }
                    var showDriveNotesBrowser by remember { mutableStateOf(false) }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_google_drive_notas_clientes"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (driveNotesConfig.isConnected) Color(0xFFF0F9FF) else Color(0xFFF8FAFC)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (driveNotesConfig.isConnected) Color(0xFFBAE6FD) else Color(0xFFE2E8F0)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mapeamento Drive • Notas Fiscais",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = "Pasta mapeada: ${driveNotesConfig.folderName}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = BelottoBluePrimary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (driveNotesConfig.isConnected) Color(0xFFE0F2FE) else Color(0xFFE2E8F0)
                                ) {
                                    Text(
                                        text = if (driveNotesConfig.isConnected) "Mapeado" else "Não conectado",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (driveNotesConfig.isConnected) BelottoBluePrimary else Color(0xFF475569),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (driveNotesConfig.lastSyncTimestamp > 0L) {
                                val notesSyncStr = java.text.SimpleDateFormat(
                                    "dd/MM/yyyy HH:mm",
                                    java.util.Locale("pt", "BR")
                                ).format(java.util.Date(driveNotesConfig.lastSyncTimestamp))
                                Text(
                                    text = "Última sincronização: ${driveNotesConfig.lastFileCount} nota(s) listada(s) ($notesSyncStr)",
                                    fontSize = 11.sp,
                                    color = Color(0xFF0369A1)
                                )
                            } else {
                                Text(
                                    text = "Sincronize com a pasta \"${driveNotesConfig.folderName}\" (incluindo subpastas por cliente) para baixar notas fiscais para o aparelho.",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showDriveNotesBrowser = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("button_open_drive_notes_browser")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Abrir & Baixar Notas", fontSize = 12.sp)
                                }

                                if (driveNotesConfig.isConnected) {
                                    TextButton(
                                        onClick = {
                                            com.example.util.GoogleDriveNotesHelper.disconnect(context)
                                            driveNotesConfig = com.example.util.GoogleDriveNotesHelper.getConfig(context)
                                            Toast.makeText(context, "Mapeamento de notas desconectado.", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Text("Desconectar", fontSize = 12.sp, color = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }

                    if (showDriveNotesBrowser) {
                        com.example.ui.components.GoogleDriveNotesBrowserDialog(
                            onConfigUpdated = { driveNotesConfig = it },
                            onDismiss = {
                                driveNotesConfig = com.example.util.GoogleDriveNotesHelper.getConfig(context)
                                showDriveNotesBrowser = false
                            }
                        )
                    }

                    // Local backups history
                    if (backupFilesList.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Backups Armazenados no Dispositivo:",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color(0xFF1E293B)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            backupFilesList.take(5).forEach { file ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color(0xFF334155))
                                            Text(
                                                "${(file.length() / 1024).coerceAtLeast(1)} KB • ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date(file.lastModified()))}",
                                                fontSize = 10.sp,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }

                                        Row {
                                            // Upload this backup file to Google Drive
                                            IconButton(
                                                onClick = {
                                                    isSyncingDrive = true
                                                    viewModel.uploadFileToDrive(uiContext = context, file = file) { outcome ->
                                                        if (outcome.needsConsentIntent != null) {
                                                            pendingDriveUploadPath = file.absolutePath
                                                            driveConsentLauncher.launch(
                                                                IntentSenderRequest.Builder(outcome.needsConsentIntent.intentSender).build()
                                                            )
                                                        } else {
                                                            isSyncingDrive = false
                                                            Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.Send,
                                                    contentDescription = "Enviar cópia para Google Drive",
                                                    tint = Color(0xFF0F766E),
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }

                                            // Share file
                                            IconButton(
                                                onClick = {
                                                    com.example.util.BackupManager.shareBackupFile(context, file)
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = BelottoBluePrimary, modifier = Modifier.size(18.dp))
                                            }

                                            // Restore from this file
                                            IconButton(
                                                onClick = {
                                                    val text = com.example.util.BackupManager.restoreBackupFromFile(file)
                                                    if (text != null) {
                                                        showRestoreConfirmDialog = text
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Restaurar este", tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Restore Confirmation Modal Dialog
            if (showRestoreConfirmDialog != null) {
                AlertDialog(
                    onDismissRequest = { showRestoreConfirmDialog = null },
                    title = { Text("Restaurar Dados do Backup?") },
                    text = {
                        Text("Esta ação irá atualizar os chamados, clientes, histórico e configurações com o conteúdo do arquivo de backup selecionado. Deseja prosseguir?")
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val contentToRestore = showRestoreConfirmDialog!!
                                showRestoreConfirmDialog = null
                                viewModel.restoreBackup(contentToRestore) { success, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                        ) {
                            Text("Sim, Restaurar")
                        }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = { showRestoreConfirmDialog = null }) {
                            Text("Cancelar")
                        }
                    }
                )
            }

            } // end isAdmin Backup & Restore section

            // Company Profile Card (Editable for Admin, Read-Only Public Info for Team Members)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isAdmin) {
                        Text(
                            text = "Dados da Empresa & Faturamento",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E293B)
                        )

                        OutlinedTextField(
                            value = companyName,
                            onValueChange = { companyName = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Nome da Empresa") },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = technicianName,
                            onValueChange = { technicianName = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Nome do Técnico Responsável") },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = document,
                            onValueChange = { document = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("CNPJ / CPF") },
                            singleLine = true
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("Telefone / WhatsApp") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = defaultRate,
                                onValueChange = { defaultRate = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("Valor/Hora Padrão (R$)") },
                                singleLine = true
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("E-mail Profissional") },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Endereço Completo") },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = website,
                            onValueChange = { website = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Site Oficial (Rodapé dos PDFs e E-mails)") },
                            singleLine = true
                        )

                        Text("Dados de Pagamento (PIX)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = BelottoBlueDark)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pixKey,
                                onValueChange = { pixKey = it },
                                modifier = Modifier.weight(1.5f),
                                label = { Text("Chave PIX") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = pixKeyType,
                                onValueChange = { pixKeyType = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("Tipo (E-mail, CNPJ...)") },
                                singleLine = true
                            )
                        }

                        OutlinedTextField(
                            value = bankInfo,
                            onValueChange = { bankInfo = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Informações Bancárias (Opcional)") },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = invoiceNotes,
                            onValueChange = { invoiceNotes = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Observações da Fatura (Garantia, etc.)") },
                            minLines = 2
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                val updated = companyProfile.copy(
                                    companyName = companyName.trim(),
                                    technicianName = technicianName.trim(),
                                    document = document.trim(),
                                    phone = phone.trim(),
                                    email = email.trim(),
                                    address = address.trim(),
                                    defaultHourlyRate = defaultRate.toDoubleOrNull() ?: 120.0,
                                    pixKey = pixKey.trim(),
                                    pixKeyType = pixKeyType.trim(),
                                    bankInfo = bankInfo.trim(),
                                    invoiceNotes = invoiceNotes.trim(),
                                    website = website.trim()
                                        .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                                        .ifBlank { "www.belottoinfo.com.br" }
                                )
                                onSaveProfile(updated)
                                Toast.makeText(context, "Configurações salvas!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Salvar Informações")
                        }
                    } else {
                        Text(
                            text = "Dados da Empresa",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E293B)
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Logotipo e dados da empresa protegidos • alteração exclusiva do Administrador",
                                fontSize = 12.sp,
                                color = Color(0xFF475569),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        if (companyProfile.companyName.isNotBlank()) {
                            Text("Empresa: ${companyProfile.companyName}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                        if (companyProfile.technicianName.isNotBlank()) {
                            Text("Responsável: ${companyProfile.technicianName}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                        if (companyProfile.document.isNotBlank()) {
                            Text("CNPJ/CPF: ${companyProfile.document}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                        if (companyProfile.phone.isNotBlank()) {
                            Text("Telefone: ${companyProfile.phone}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                        if (companyProfile.email.isNotBlank()) {
                            Text("E-mail: ${companyProfile.email}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                        if (companyProfile.address.isNotBlank()) {
                            Text("Endereço: ${companyProfile.address}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                        if (companyProfile.website.isNotBlank()) {
                            Text("Site: ${companyProfile.website}", fontSize = 13.sp, color = Color(0xFF334155))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(30.dp))
        }
    }
}
