package com.gazneftgroup.mail.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gazneftgroup.mail.BuildConfig
import com.gazneftgroup.mail.data.auth.AuthRepository
import com.gazneftgroup.mail.domain.model.AgeBand
import com.gazneftgroup.mail.domain.model.AgeGate
import com.gazneftgroup.mail.ui.components.ErrorBanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.FormatStyle
import javax.inject.Inject

enum class GateStep { BIRTHDAY, TEEN_CONSENT, BLOCKED }

data class AgeGateUiState(
    val step: GateStep = GateStep.BIRTHDAY,
    val birthday: LocalDate? = null,
    val parentEmail: String = "",
    val consentChecked: Boolean = false,
    val privacyChecked: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class AgeGateViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AgeGateUiState())
    val uiState: StateFlow<AgeGateUiState> = _uiState.asStateFlow()

    private val _verified = MutableStateFlow(false)
    val verified: StateFlow<Boolean> = _verified.asStateFlow()

    fun onBirthdayPicked(date: LocalDate) {
        _uiState.update { it.copy(birthday = date, error = null) }
    }

    fun onParentEmailChanged(value: String) {
        _uiState.update { it.copy(parentEmail = value) }
    }

    fun onConsentChanged(value: Boolean) {
        _uiState.update { it.copy(consentChecked = value) }
    }

    fun onPrivacyChanged(value: Boolean) {
        _uiState.update { it.copy(privacyChecked = value) }
    }

    fun continueFromBirthday() {
        val birthday = _uiState.value.birthday ?: return
        when (AgeGate.bandFor(birthday, LocalDate.now())) {
            AgeBand.ADULT_18_PLUS -> save(birthday, AgeBand.ADULT_18_PLUS)
            AgeBand.TEEN_13_17 -> _uiState.update { it.copy(step = GateStep.TEEN_CONSENT) }
            AgeBand.UNDER_13 -> _uiState.update { it.copy(step = GateStep.BLOCKED) }
        }
    }

    fun submitTeenConsent() {
        val state = _uiState.value
        val birthday = state.birthday ?: return
        if (!state.consentChecked || state.parentEmail.isBlank() || !state.parentEmail.contains("@")) return
        save(birthday, AgeBand.TEEN_13_17, consentEmail = state.parentEmail.trim())
    }

    private fun save(birthday: LocalDate, band: AgeBand, consentEmail: String? = null) {
        _uiState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            runCatching {
                authRepository.saveAgeGate(
                    birthYear = birthday.year,
                    band = band,
                    parentalConsent = band == AgeBand.ADULT_18_PLUS || consentEmail != null,
                    parentEmail = consentEmail,
                )
            }.onSuccess {
                _verified.value = true
            }.onFailure { e ->
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "Couldn't save. Try again.") }
            }
        }
    }

    fun deleteAndSignOut(onDone: () -> Unit) {
        viewModelScope.launch {
            authRepository.deleteAccountAndSignOut()
            onDone()
        }
    }
}

/** Blocking age check shown after every sign-in until the profile carries an age band. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgeGateScreen(
    onVerified: () -> Unit,
    onSignedOut: () -> Unit,
    viewModel: AgeGateViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val verified by viewModel.verified.collectAsState()
    var pickerOpen by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(verified) {
        if (verified) onVerified()
    }

    if (pickerOpen) {
        val today = LocalDate.now()
        val pickerState = rememberDatePickerState(
            yearRange = 1900..today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    utcTimeMillis <= System.currentTimeMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickerOpen = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
                            viewModel.onBirthdayPicked(date)
                        }
                        pickerOpen = false
                    },
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { pickerOpen = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (uiState.step) {
                GateStep.BIRTHDAY -> BirthdayStep(
                    birthday = uiState.birthday,
                    privacyChecked = uiState.privacyChecked,
                    isSaving = uiState.isSaving,
                    error = uiState.error,
                    onPickBirthday = { pickerOpen = true },
                    onPrivacyChanged = viewModel::onPrivacyChanged,
                    onContinue = viewModel::continueFromBirthday,
                )
                GateStep.TEEN_CONSENT -> TeenConsentStep(
                    parentEmail = uiState.parentEmail,
                    consentChecked = uiState.consentChecked,
                    isSaving = uiState.isSaving,
                    error = uiState.error,
                    onParentEmailChanged = viewModel::onParentEmailChanged,
                    onConsentChanged = viewModel::onConsentChanged,
                    onSubmit = viewModel::submitTeenConsent,
                )
                GateStep.BLOCKED -> BlockedStep(
                    onDeleteAndSignOut = { viewModel.deleteAndSignOut(onSignedOut) },
                )
            }
        }
    }
}

@Composable
private fun BirthdayStep(
    birthday: LocalDate?,
    privacyChecked: Boolean,
    isSaving: Boolean,
    error: String?,
    onPickBirthday: () -> Unit,
    onPrivacyChanged: (Boolean) -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    Icon(
        Icons.Outlined.Cake,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(56.dp),
    )
    Spacer(Modifier.height(16.dp))
    Text("How old are you?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(
        "GNmail asks everyone once, so younger users get the right protection. Only your birth year is kept.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(24.dp))
    OutlinedButton(
        onClick = onPickBirthday,
        modifier = Modifier.fillMaxWidth().height(54.dp),
    ) {
        Text(
            birthday?.format(java.time.format.DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
                ?: "Pick your birthday",
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    Spacer(Modifier.height(16.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Checkbox(checked = privacyChecked, onCheckedChange = onPrivacyChanged)
        Spacer(Modifier.width(8.dp))
        Text(
            "I have read and agree to the Privacy Policy.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
    TextButton(
        onClick = {
            val url = BuildConfig.API_BASE_URL.trimEnd('/') + "/?page=privacy"
            CustomTabsIntent.Builder().build().launchUrl(context, url.toUri())
        }
    ) { Text("Read the Privacy Policy") }
    Spacer(Modifier.height(8.dp))
    error?.let { ErrorBanner(text = it) }
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = onContinue,
        enabled = birthday != null && privacyChecked && !isSaving,
        modifier = Modifier.fillMaxWidth().height(54.dp),
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text("Continue")
        }
    }
}

@Composable
private fun TeenConsentStep(
    parentEmail: String,
    consentChecked: Boolean,
    isSaving: Boolean,
    error: String?,
    onParentEmailChanged: (String) -> Unit,
    onConsentChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
) {
    Icon(
        Icons.Outlined.FamilyRestroom,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(56.dp),
    )
    Spacer(Modifier.height(16.dp))
    Text("One more step", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(
        "You're under 18, so a parent or guardian needs to agree to you using GNmail. Ask them now — it takes ten seconds.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(20.dp))
    OutlinedTextField(
        value = parentEmail,
        onValueChange = onParentEmailChanged,
        label = { Text("Parent / guardian email") },
        placeholder = { Text("parent@example.com") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(12.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Checkbox(checked = consentChecked, onCheckedChange = onConsentChanged)
        Spacer(Modifier.width(8.dp))
        Text(
            "I am the parent/guardian, or I have their permission to use GNmail.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Spacer(Modifier.height(8.dp))
    error?.let { ErrorBanner(text = it) }
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = onSubmit,
        enabled = consentChecked && parentEmail.contains("@") && !isSaving,
        modifier = Modifier.fillMaxWidth().height(54.dp),
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text("I agree — continue")
        }
    }
}

@Composable
private fun BlockedStep(onDeleteAndSignOut: () -> Unit) {
    Icon(
        Icons.Outlined.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(56.dp),
    )
    Spacer(Modifier.height(16.dp))
    Text("Sorry, you're too young", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(
        "GNmail is only for people aged 13 and over. Your sign-in will be removed from this device. Please come back with a parent or guardian when you're older!",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(24.dp))
    Button(onClick = onDeleteAndSignOut, modifier = Modifier.fillMaxWidth().height(54.dp)) {
        Text("OK, sign me out")
    }
}
