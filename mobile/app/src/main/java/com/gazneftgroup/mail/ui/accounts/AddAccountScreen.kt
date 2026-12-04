package com.gazneftgroup.mail.ui.accounts

import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gazneftgroup.mail.core.network.MailApi
import com.gazneftgroup.mail.data.account.AccountRepository
import com.gazneftgroup.mail.data.account.OAuthStateStore
import com.gazneftgroup.mail.data.account.ConnectionTest
import com.gazneftgroup.mail.domain.model.ProviderPreset
import com.gazneftgroup.mail.domain.model.ProviderPresets
import com.gazneftgroup.mail.ui.components.ErrorBanner
import com.gazneftgroup.mail.ui.theme.GazneftMotion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AddAccountUiState(
    val provider: ProviderPreset = ProviderPresets.Gmail,
    val label: String = "",
    val email: String = "",
    val password: String = "",
    val imapHost: String = ProviderPresets.Gmail.imapHost,
    val imapPort: String = ProviderPresets.Gmail.imapPort.toString(),
    val smtpHost: String = ProviderPresets.Gmail.smtpHost,
    val smtpPort: String = ProviderPresets.Gmail.smtpPort.toString(),
    val isFetchingOAuthUrl: Boolean = false,
    val isTesting: Boolean = false,
    val isSaving: Boolean = false,
    val testResult: ConnectionTest? = null,
    val error: String? = null,
) {
    val canSave: Boolean
        get() = !isSaving && !isTesting &&
            email.isNotBlank() && password.isNotBlank() &&
            imapHost.isNotBlank() && imapPort.toIntOrNull() != null &&
            smtpHost.isNotBlank() && smtpPort.toIntOrNull() != null
}

@HiltViewModel
class AddAccountViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val api: MailApi,
    private val oauthState: OAuthStateStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddAccountUiState())
    val uiState: StateFlow<AddAccountUiState> = _uiState.asStateFlow()

    private val _openUrl = Channel<String>(Channel.BUFFERED)
    val openUrl = _openUrl.receiveAsFlow()

    private val _saved = Channel<Unit>(Channel.BUFFERED)
    val saved = _saved.receiveAsFlow()

    fun selectProvider(preset: ProviderPreset) {
        _uiState.update {
            it.copy(
                provider = preset,
                imapHost = preset.imapHost,
                imapPort = preset.imapPort.toString(),
                smtpHost = preset.smtpHost,
                smtpPort = preset.smtpPort.toString(),
                testResult = null,
                error = null,
            )
        }
    }

    fun onLabelChanged(v: String) = _uiState.update { it.copy(label = v) }
    fun onEmailChanged(v: String) = _uiState.update { it.copy(email = v, testResult = null) }
    fun onPasswordChanged(v: String) = _uiState.update { it.copy(password = v, testResult = null) }
    fun onImapHostChanged(v: String) = _uiState.update { it.copy(imapHost = v, testResult = null) }
    fun onImapPortChanged(v: String) = _uiState.update { it.copy(imapPort = v.filter(Char::isDigit).take(5), testResult = null) }
    fun onSmtpHostChanged(v: String) = _uiState.update { it.copy(smtpHost = v, testResult = null) }
    fun onSmtpPortChanged(v: String) = _uiState.update { it.copy(smtpPort = v.filter(Char::isDigit).take(5), testResult = null) }

    fun connectWithOAuth(oauthProvider: String) {
        val state = _uiState.value
        if (state.isFetchingOAuthUrl) return
        _uiState.update { it.copy(isFetchingOAuthUrl = true, error = null) }
        viewModelScope.launch {
            try {
                // Fresh nonce per attempt: the callback screen only accepts a
                // deeplink echoing this value, so injected replies fail (M-2).
                val nonce = oauthState.issue()
                val response = if (oauthProvider == "google") api.googleAuthUrl(state = nonce) else api.microsoftAuthUrl(state = nonce)
                val url = response.url
                if (url.isNullOrBlank()) {
                    _uiState.update { it.copy(error = response.error ?: "Couldn't start sign-in. Try again.") }
                } else {
                    _openUrl.send(url)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Couldn't start sign-in. Try again.") }
            } finally {
                _uiState.update { it.copy(isFetchingOAuthUrl = false) }
            }
        }
    }

    fun testConnection() {
        val state = _uiState.value
        val imapPort = state.imapPort.toIntOrNull()
        val smtpPort = state.smtpPort.toIntOrNull()
        if (state.email.isBlank() || state.password.isBlank() ||
            state.imapHost.isBlank() || imapPort == null ||
            state.smtpHost.isBlank() || smtpPort == null
        ) {
            _uiState.update { it.copy(error = "Fill in every field before testing.") }
            return
        }
        _uiState.update { it.copy(isTesting = true, testResult = null, error = null) }
        viewModelScope.launch {
            val imap = accountRepository.testConnection(state.imapHost, imapPort, state.email, state.password, "imap")
            val result = if (imap is ConnectionTest.Ok) {
                when (val smtp = accountRepository.testConnection(state.smtpHost, smtpPort, state.email, state.password, "smtp")) {
                    is ConnectionTest.Ok -> ConnectionTest.Ok
                    is ConnectionTest.Failed -> ConnectionTest.Failed("SMTP failed: ${smtp.message}")
                }
            } else {
                ConnectionTest.Failed("IMAP failed: ${(imap as ConnectionTest.Failed).message}")
            }
            _uiState.update { it.copy(isTesting = false, testResult = result) }
        }
    }

    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        _uiState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            runCatching {
                accountRepository.addManualAccount(
                    email = state.email,
                    label = state.label.ifBlank { state.email },
                    provider = state.provider.id,
                    imapHost = state.imapHost,
                    imapPort = state.imapPort.toInt(),
                    smtpHost = state.smtpHost,
                    smtpPort = state.smtpPort.toInt(),
                    password = state.password,
                    color = state.provider.colorHex,
                )
            }.onSuccess {
                _saved.send(Unit)
            }.onFailure { e ->
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "Couldn't save this account.") }
            }
        }
    }
}

/** Links a new mailbox via one-tap OAuth or the manual IMAP/SMTP form. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddAccountScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: AddAccountViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var entered by remember { mutableStateOf(false) }
    val enterProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(GazneftMotion.Medium, easing = GazneftMotion.EmphasizedEasing),
        label = "addAccountEnter",
    )
    LaunchedEffect(Unit) { entered = true }

    LaunchedEffect(viewModel) {
        viewModel.openUrl.collect { url ->
            CustomTabsIntent.Builder().build().launchUrl(context, url.toUri())
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.saved.collect {
            (context as? android.app.Activity)?.window?.decorView
                ?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            onSaved()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Add account", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .graphicsLayer {
                    alpha = enterProgress
                    translationY = (1f - enterProgress) * 48f
                }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Choose provider",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProviderPresets.all.forEach { preset ->
                    FilterChip(
                        selected = uiState.provider.id == preset.id,
                        onClick = { viewModel.selectProvider(preset) },
                        label = { Text(preset.label) },
                    )
                }
            }

            if (uiState.provider.oauthSupported) {
                Button(
                    onClick = {
                        viewModel.connectWithOAuth(if (uiState.provider.id == "gmail") "google" else "microsoft")
                    },
                    enabled = !uiState.isFetchingOAuthUrl,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    if (uiState.isFetchingOAuthUrl) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Connect with ${if (uiState.provider.id == "gmail") "Google" else "Microsoft"}")
                    }
                }
                Text(
                    "Fastest: signs in with the provider, no passwords to type.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    Text(
                        "OR ADD MANUALLY",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }
            }

            AccountField(
                label = "Label",
                value = uiState.label,
                onValueChange = viewModel::onLabelChanged,
                placeholder = "Work, Personal, …",
            )
            AccountField(
                label = "Email address",
                value = uiState.email,
                onValueChange = viewModel::onEmailChanged,
                placeholder = "name@example.com",
                keyboardType = KeyboardType.Email,
            )
            AccountField(
                label = "App password",
                value = uiState.password,
                onValueChange = viewModel::onPasswordChanged,
                placeholder = "••••••••",
                keyboardType = KeyboardType.Password,
                isPassword = true,
                supportingText = uiState.provider.passwordHint,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountField(
                    label = "IMAP host",
                    value = uiState.imapHost,
                    onValueChange = viewModel::onImapHostChanged,
                    placeholder = "imap.example.com",
                    modifier = Modifier.weight(1f),
                )
                AccountField(
                    label = "Port",
                    value = uiState.imapPort,
                    onValueChange = viewModel::onImapPortChanged,
                    placeholder = "993",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.width(96.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountField(
                    label = "SMTP host",
                    value = uiState.smtpHost,
                    onValueChange = viewModel::onSmtpHostChanged,
                    placeholder = "smtp.example.com",
                    modifier = Modifier.weight(1f),
                )
                AccountField(
                    label = "Port",
                    value = uiState.smtpPort,
                    onValueChange = viewModel::onSmtpPortChanged,
                    placeholder = "587",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.width(96.dp),
                )
            }

            uiState.testResult?.let { result ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    when (result) {
                        is ConnectionTest.Ok -> {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Connection successful!", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                        is ConnectionTest.Failed -> {
                            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(result.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            uiState.error?.let { ErrorBanner(text = it) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                OutlinedButton(
                    onClick = viewModel::testConnection,
                    enabled = !uiState.isTesting && !uiState.isSaving,
                    modifier = Modifier.weight(1f).height(50.dp),
                ) {
                    if (uiState.isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Test")
                    }
                }
                Button(
                    onClick = viewModel::save,
                    enabled = uiState.canSave,
                    modifier = Modifier.weight(1f).height(50.dp),
                ) {
                    if (uiState.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Save account")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AccountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    supportingText: String? = null,
) {
    Column(modifier = modifier) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            supportingText = supportingText?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
