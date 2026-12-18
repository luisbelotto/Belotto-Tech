package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.cloud.CloudSessionState
import com.example.data.cloud.CloudSyncStatus
import com.example.data.cloud.TeamRole
import com.example.data.cloud.WorkspaceJoinRequest
import com.example.data.repository.LocalDatabaseSnapshot
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.FirebaseAuthHelper
import com.example.util.GoogleSignInOutcome
import kotlinx.coroutines.launch

@Composable
fun CloudAuthScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        isSigningIn = true
        FirebaseAuthHelper.attemptAutoSignIn(context)
        isSigningIn = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFFF8FAFC))
                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(18.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo_belotto_horizontal),
                        contentDescription = "Belotto Tech",
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Text(
                    text = "Sincronização em Equipe",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = BelottoBlueDark,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Entre com sua conta Google para sincronizar chamados, clientes e orçamentos entre diferentes telefones em tempo real, com controle de permissões por perfil.",
                    fontSize = 13.sp,
                    color = Color(0xFF475569),
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AuthFeatureRow(
                            icon = Icons.Default.Refresh,
                            text = "Multi-aparelho: cada técnico usa a própria conta Google."
                        )
                        AuthFeatureRow(
                            icon = Icons.Default.Lock,
                            text = "Perfis Administrador e Equipe com acesso restrito ao financeiro e contratos."
                        )
                        AuthFeatureRow(
                            icon = Icons.Default.Phone,
                            text = "Fotos e anexos permanecem locais no dispositivo de origem."
                        )
                    }
                }

                if (!authError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            fontSize = 12.sp,
                            color = Color(0xFFB91C1C),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isSigningIn) return@Button
                        authError = null
                        isSigningIn = true
                        scope.launch {
                            when (val outcome = FirebaseAuthHelper.signInWithGoogleInteractive(context)) {
                                is GoogleSignInOutcome.Success -> {
                                    isSigningIn = false
                                }
                                GoogleSignInOutcome.Cancelled -> {
                                    isSigningIn = false
                                }
                                is GoogleSignInOutcome.Error -> {
                                    isSigningIn = false
                                    authError = outcome.message
                                }
                            }
                        }
                    },
                    enabled = !isSigningIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("button_google_sign_in"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Conectando conta Google...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Entrar com Google", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = BelottoBluePrimary, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = text, fontSize = 12.sp, color = Color(0xFF334155))
    }
}

@Composable
fun CloudSyncStatusGateScreen(
    title: String,
    subtitle: String,
    progressFraction: Float? = null,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    onSignOut: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (errorMessage != null) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color(0xFFDC2626),
                        modifier = Modifier.size(44.dp)
                    )
                } else {
                    CircularProgressIndicator(
                        color = BelottoBluePrimary,
                        modifier = Modifier.size(42.dp)
                    )
                }

                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A),
                    textAlign = TextAlign.Center
                )

                Text(
                    text = errorMessage ?: subtitle,
                    fontSize = 13.sp,
                    color = if (errorMessage != null) Color(0xFFB91C1C) else Color(0xFF475569),
                    textAlign = TextAlign.Center
                )

                if (progressFraction != null) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = BelottoBluePrimary
                    )
                }

                if (onRetry != null && errorMessage != null) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tentar Novamente", fontWeight = FontWeight.Bold)
                    }
                }

                if (onSignOut != null) {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Trocar Conta Google")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceSetupScreen(
    setupState: CloudSessionState.NeedsWorkspaceSetup,
    localSnapshot: LocalDatabaseSnapshot,
    onCreateWorkspace: (String) -> Unit,
    onJoinWorkspace: (String) -> Unit,
    onCancelPendingJoin: () -> Unit,
    onSignOut: () -> Unit
) {
    var mode by remember { mutableStateOf(0) } // 0 = Criar Equipe (Admin), 1 = Entrar com Código
    var workspaceName by remember(localSnapshot.companyProfile.companyName) {
        mutableStateOf(localSnapshot.companyProfile.companyName.ifBlank { "Belotto Informática" })
    }
    var inviteCodeInput by remember { mutableStateOf("") }
    var showJoinOverwriteConfirm by remember { mutableStateOf(false) }

    val localRecordCount = remember(localSnapshot) {
        localSnapshot.clients.size +
            localSnapshot.tickets.size +
            localSnapshot.quotes.size +
            localSnapshot.contracts.size +
            localSnapshot.sales.size +
            localSnapshot.costs.size
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configurar Sincronização", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(BackgroundLight)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = BelottoBluePrimary, modifier = Modifier.size(34.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = setupState.displayName.ifBlank { "Conta Conectada" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = setupState.email,
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }

            if (!setupState.pendingWorkspaceId.isNullOrBlank()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_pending_join_approval"),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color(0xFFB45309),
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Aguardando aprovação do Administrador",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF92400E)
                            )
                        }
                        Text(
                            text = "Solicitação enviada para \"${setupState.pendingWorkspaceName.orEmpty()}\" (código ${setupState.pendingInviteCode.orEmpty()}). Assim que o administrador aprovar em Ajustes > Equipe, este aparelho será sincronizado automaticamente.",
                            fontSize = 13.sp,
                            color = Color(0xFF78350F)
                        )
                        OutlinedButton(
                            onClick = onCancelPendingJoin,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFB45309))
                        ) {
                            Text("Usar outro código ou criar equipe", color = Color(0xFF92400E), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                if (setupState.pendingStatus == "REJECTED") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Sua solicitação anterior não foi aceita pelo administrador. Peça um novo código ou crie sua própria equipe.",
                            fontSize = 12.sp,
                            color = Color(0xFFB91C1C),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        label = { Text("Criar Equipe (Admin)", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("tab_setup_create_workspace"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BelottoBluePrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = { Text("Entrar com Código", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("tab_setup_join_workspace"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BelottoBluePrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                if (mode == 0) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Ativar como Administrador Principal",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = BelottoBlueDark
                            )
                            Text(
                                text = "Todos os cadastros já existentes neste aparelho serão enviados automaticamente para a nuvem e compartilhados em tempo real com sua equipe.",
                                fontSize = 13.sp,
                                color = Color(0xFF475569)
                            )

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BelottoCyanLight,
                                border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Dados prontos para envio automático:",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BelottoBlueDark
                                    )
                                    Text(
                                        text = "${localSnapshot.clients.size} cliente(s) • ${localSnapshot.tickets.size} chamado(s) • ${localSnapshot.quotes.size} orçamento(s) • ${localSnapshot.contracts.size} contrato(s) • ${localSnapshot.sales.size} venda(s) • ${localSnapshot.costs.size} custo(s)",
                                        fontSize = 12.sp,
                                        color = Color(0xFF0F172A)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = workspaceName,
                                onValueChange = { workspaceName = it },
                                label = { Text("Nome da Empresa / Equipe") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_workspace_name")
                            )

                            Button(
                                onClick = { onCreateWorkspace(workspaceName) },
                                enabled = workspaceName.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("button_create_workspace"),
                                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Criar Equipe e Enviar Dados para Nuvem", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Entrar em Equipe Existente",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = BelottoBlueDark
                            )
                            Text(
                                text = "Peça ao Administrador o código de convite (ex: BLT-8K2M9P) gerado na aba Ajustes > Equipe do aparelho principal.",
                                fontSize = 13.sp,
                                color = Color(0xFF475569)
                            )

                            OutlinedTextField(
                                value = inviteCodeInput,
                                onValueChange = { inviteCodeInput = it.uppercase() },
                                label = { Text("Código de Convite") },
                                placeholder = { Text("BLT-XXXXXX") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_invite_code")
                            )

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF8FAFC),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Por segurança, novos aparelhos entram inicialmente no perfil Equipe (sem acesso ao financeiro, contratos fixos, logotipo ou valores em relatórios e RAT).",
                                    fontSize = 12.sp,
                                    color = Color(0xFF475569),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            Button(
                                onClick = {
                                    if (localRecordCount > 0) {
                                        showJoinOverwriteConfirm = true
                                    } else {
                                        onJoinWorkspace(inviteCodeInput)
                                    }
                                },
                                enabled = inviteCodeInput.trim().length >= 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("button_join_workspace"),
                                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Solicitar Acesso à Equipe", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("button_setup_sign_out"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sair desta Conta Google")
            }
        }
    }

    if (showJoinOverwriteConfirm) {
        AlertDialog(
            onDismissRequest = { showJoinOverwriteConfirm = false },
            title = { Text("Substituir base local pela da equipe?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Este aparelho possui $localRecordCount registro(s) local(is). Ao entrar em uma equipe existente, o aplicativo passará a exibir os dados compartilhados pelo Administrador na nuvem. Se quiser preservar dados deste aparelho, use \"Criar Equipe (Admin)\"."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showJoinOverwriteConfirm = false
                        onJoinWorkspace(inviteCodeInput)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                ) {
                    Text("Entrar na Equipe")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showJoinOverwriteConfirm = false }) {
                    Text("Voltar")
                }
            }
        )
    }
}

@Composable
fun TeamManagementSettingsCard(
    readyState: CloudSessionState.Ready,
    currentUserUid: String,
    currentUserEmail: String,
    pendingRequests: List<WorkspaceJoinRequest>,
    onCopyInviteCode: (String) -> Unit,
    onRegenerateInviteCode: () -> Unit,
    onApproveRequest: (WorkspaceJoinRequest) -> Unit,
    onRejectRequest: (String) -> Unit,
    onChangeMemberRole: (String, TeamRole) -> Unit,
    onRemoveMember: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val workspace = readyState.workspace
    val isAdmin = readyState.currentRole == TeamRole.ADMIN
    var showSignOutConfirm by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_team_cloud_sync"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFBAE6FD))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Icon(Icons.Default.Person, contentDescription = null, tint = BelottoBluePrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Sincronização & Equipe",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = workspace.name.ifBlank { "Equipe na Nuvem" },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BelottoBluePrimary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isAdmin) Color(0xFFDBEAFE) else Color(0xFFF1F5F9)
                ) {
                    Text(
                        text = readyState.currentRole.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isAdmin) BelottoBlueDark else Color(0xFF334155),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentUserEmail.ifBlank { "Conta Google conectada" },
                    fontSize = 12.sp,
                    color = Color(0xFF475569),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val isSynced = readyState.syncStatus == CloudSyncStatus.SYNCED
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSynced) Color(0xFFDCFCE7) else Color(0xFFFEF3C7)
                ) {
                    Text(
                        text = readyState.syncStatus.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSynced) Color(0xFF166534) else Color(0xFFB45309),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (isAdmin) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BelottoCyanLight,
                    border = BorderStroke(1.dp, Color(0xFF7DD3FC)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Código de Convite da Equipe",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BelottoBlueDark
                        )
                        Text(
                            text = workspace.inviteCode,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.5.sp,
                            color = BelottoBluePrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Código Belotto Tech", workspace.inviteCode))
                                    onCopyInviteCode(workspace.inviteCode)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("button_copy_invite_code"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copiar", fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Entre na equipe ${workspace.name} no app Belotto Tech usando sua conta Google e o código: ${workspace.inviteCode}"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Compartilhar código da equipe"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("button_share_invite_code"),
                                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Compartilhar", fontSize = 12.sp)
                            }
                        }
                        TextButton(
                            onClick = onRegenerateInviteCode,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gerar novo código de convite", fontSize = 12.sp)
                        }
                    }
                }

                if (pendingRequests.isNotEmpty()) {
                    Text(
                        text = "Solicitações Pendentes (${pendingRequests.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFB45309)
                    )
                    pendingRequests.forEach { req ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFFEF3C7),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${req.displayName} (${req.email})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF78350F)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onApproveRequest(req) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("button_approve_join_${req.requesterUid}"),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Aprovar (Equipe)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectRequest(req.requesterUid) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("button_reject_join_${req.requesterUid}"),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Recusar", fontSize = 12.sp, color = Color(0xFFDC2626))
                                    }
                                }
                            }
                        }
                    }
                }

                if (workspace.membersInfo.isNotEmpty()) {
                    Text(
                        text = "Integrantes e Permissões (${workspace.membersInfo.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1E293B)
                    )
                    workspace.membersInfo.forEach { member ->
                        val isOwner = member.uid == workspace.ownerUid
                        val isSelf = member.uid == currentUserUid
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = buildString {
                                                append(member.name.ifBlank { member.email })
                                                if (isOwner) append(" (Principal)")
                                                else if (isSelf) append(" (Você)")
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = Color(0xFF0F172A)
                                        )
                                        Text(
                                            text = member.email,
                                            fontSize = 11.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                    if (!isOwner && !isSelf) {
                                        IconButton(
                                            onClick = { onRemoveMember(member.uid) }
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Remover integrante",
                                                tint = Color(0xFFEF4444)
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TeamRole.entries.forEach { roleOption ->
                                        val selected = member.role == roleOption
                                        FilterChip(
                                            selected = selected,
                                            enabled = !isOwner,
                                            onClick = {
                                                if (member.role != roleOption) {
                                                    onChangeMemberRole(member.uid, roleOption)
                                                }
                                            },
                                            label = { Text(roleOption.label, fontSize = 11.sp) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Perfil Equipe: você tem acesso a Chamados, Orçamentos, Clientes, RAT sem valores e Relatórios de Atendimento sem valores. Módulos financeiros, contratos fixos e edição de dados da empresa são exclusivos do Administrador.",
                        fontSize = 12.sp,
                        color = Color(0xFF475569),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = { showSignOutConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("button_cloud_sign_out"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFFEF4444))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sair da Conta Google", color = Color(0xFFEF4444), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sair da Conta Google?", fontWeight = FontWeight.Bold) },
            text = { Text("Você poderá entrar novamente com a mesma conta Google ou escolher outra conta da equipe.") },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Sair")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
