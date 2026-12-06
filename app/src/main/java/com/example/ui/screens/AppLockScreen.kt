package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.AppAuthMode
import com.example.util.AppSecurityConfig
import com.example.util.AppSecurityManager
import com.example.util.BiometricAvailability

@Composable
fun AppLockScreen(
    securityConfig: AppSecurityConfig,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricAvailability = remember(context) {
        AppSecurityManager.checkBiometricAvailability(context)
    }

    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var biometricPromptAttempted by remember { mutableStateOf(false) }

    val supportsBiometric = biometricAvailability == BiometricAvailability.AVAILABLE ||
        (securityConfig.authMode == AppAuthMode.BIOMETRIC_ONLY && AppSecurityManager.canUseDeviceCredentialOrBiometric(context))

    val showPasswordSection = when (securityConfig.authMode) {
        AppAuthMode.PASSWORD_ONLY -> true
        AppAuthMode.BIOMETRIC_OR_PASSWORD -> true
        AppAuthMode.BIOMETRIC_ONLY -> !supportsBiometric && securityConfig.hasPasswordConfigured
    }

    val showBiometricSection = securityConfig.authMode != AppAuthMode.PASSWORD_ONLY && supportsBiometric

    fun triggerBiometric() {
        if (activity == null) {
            errorMessage = "Não foi possível abrir o leitor biométrico nesta tela."
            return
        }
        errorMessage = null
        val allowCredentialFallback = securityConfig.authMode == AppAuthMode.BIOMETRIC_ONLY || !securityConfig.hasPasswordConfigured
        AppSecurityManager.launchBiometricPrompt(
            activity = activity,
            allowDeviceCredentialFallback = allowCredentialFallback,
            title = "Belotto Informática",
            subtitle = "Confirme sua identidade para acessar o aplicativo",
            negativeButtonText = "Usar Senha",
            onSuccess = {
                errorMessage = null
                onUnlocked()
            },
            onErrorOrCancelled = { code, msg ->
                if (code != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    code != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED &&
                    code != androidx.biometric.BiometricPrompt.ERROR_CANCELED &&
                    msg.isNotBlank()
                ) {
                    errorMessage = msg
                }
            }
        )
    }

    LaunchedEffect(securityConfig.authMode, supportsBiometric) {
        if (showBiometricSection && !biometricPromptAttempted) {
            biometricPromptAttempted = true
            triggerBiometric()
        }
    }

    fun submitPassword() {
        if (passwordInput.isEmpty()) {
            errorMessage = "Digite sua senha para desbloquear."
            return
        }
        if (AppSecurityManager.verifyPassword(context, passwordInput)) {
            errorMessage = null
            passwordInput = ""
            onUnlocked()
        } else {
            errorMessage = "Senha incorreta. Tente novamente."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFF0F9FF), Color(0xFFE0F2FE), Color(0xFFF8FAFC))
                )
            )
            .systemBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(BelottoCyanLight)
                        .border(1.dp, Color(0xFF7DD3FC), RoundedCornerShape(18.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo_belotto_horizontal),
                        contentDescription = "Logo Belotto Informática",
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(BelottoBluePrimary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Aplicativo Protegido",
                        tint = BelottoBluePrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Aplicativo Bloqueado",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = BelottoBlueDark,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when (securityConfig.authMode) {
                            AppAuthMode.PASSWORD_ONLY -> "Informe sua senha para acessar os dados da Belotto Informática."
                            AppAuthMode.BIOMETRIC_ONLY -> "Use sua biometria ou credencial do dispositivo para continuar."
                            AppAuthMode.BIOMETRIC_OR_PASSWORD -> "Desbloqueie com sua biometria ou digite a senha configurada."
                        },
                        fontSize = 13.sp,
                        color = Color(0xFF64748B),
                        textAlign = TextAlign.Center
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFFFEF2F2),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFDC2626),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage ?: "",
                                fontSize = 12.sp,
                                color = Color(0xFF991B1B),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (showBiometricSection) {
                    Button(
                        onClick = { triggerBiometric() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("button_unlock_biometric"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Desbloquear com Biometria",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }

                if (showPasswordSection) {
                    if (showBiometricSection) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFE2E8F0))
                            Text(
                                text = " ou digite a senha ",
                                fontSize = 11.sp,
                                color = Color(0xFF64748B)
                            )
                            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFE2E8F0))
                        }
                    }

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            if (errorMessage != null) errorMessage = null
                        },
                        label = { Text("Senha de Acesso") },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitPassword() }),
                        trailingIcon = {
                            TextButton(onClick = { passwordVisible = !passwordVisible }) {
                                Text(
                                    text = if (passwordVisible) "Ocultar" else "Ver",
                                    fontSize = 11.sp,
                                    color = BelottoBluePrimary
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_lock_password"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    Button(
                        onClick = { submitPassword() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("button_unlock_password"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showBiometricSection) Color(0xFF0F766E) else BelottoBluePrimary
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Entrar com Senha",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                } else if (!showBiometricSection) {
                    Text(
                        text = "Biometria indisponível neste dispositivo. Configure um bloqueio de tela nas configurações do Android.",
                        fontSize = 12.sp,
                        color = Color(0xFFB45309),
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(
                        onClick = { triggerBiometric() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tentar Novamente")
                    }
                }
            }
        }
    }
}
