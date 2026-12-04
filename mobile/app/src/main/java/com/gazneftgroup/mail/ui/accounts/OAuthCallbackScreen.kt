package com.gazneftgroup.mail.ui.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gazneftgroup.mail.data.account.AccountRepository
import com.gazneftgroup.mail.data.account.OAuthResult
import com.gazneftgroup.mail.data.account.OAuthStateStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface OAuthCallbackUiState {
    data object Saving : OAuthCallbackUiState
    data class Success(val email: String) : OAuthCallbackUiState
    data class Error(val message: String) : OAuthCallbackUiState
}

@HiltViewModel
class OAuthCallbackViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val accountRepository: AccountRepository,
    private val oauthState: OAuthStateStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow<OAuthCallbackUiState>(OAuthCallbackUiState.Saving)
    val uiState: StateFlow<OAuthCallbackUiState> = _uiState.asStateFlow()

    private var handled = false

    init {
        val provider: String? = savedStateHandle["provider"]
        val payload: String? = savedStateHandle["payload"]
        val state: String? = savedStateHandle["state"]
        // Reject deeplinks that don't match our own outstanding request:
        // any on-device app can fire the custom scheme (M-2).
        if (!oauthState.consume(state)) {
            _uiState.value = OAuthCallbackUiState.Error(
                "This sign-in reply doesn't match your request. Please try connecting again."
            )
        } else {
            handle(provider, payload)
        }
    }

    fun retry(provider: String?, payload: String?) {
        _uiState.value = OAuthCallbackUiState.Saving
        handle(provider, payload)
    }

    private fun handle(provider: String?, payload: String?) {
        if (handled) return
        handled = true
        viewModelScope.launch {
            val result = OAuthResult.parse(provider, payload)
            if (result == null) {
                _uiState.value = OAuthCallbackUiState.Error(
                    "The sign-in reply was incomplete. Please try connecting again."
                )
                handled = false
                return@launch
            }
            runCatching { accountRepository.addOAuthAccount(result) }
                .onSuccess { _uiState.value = OAuthCallbackUiState.Success(result.email) }
                .onFailure { e ->
                    handled = false
                    _uiState.value = OAuthCallbackUiState.Error(
                        e.message ?: "Couldn't save this account. Try again."
                    )
                }
        }
    }
}

/** Landing screen for the OAuth deep link. The browser tab bounces here after sign-in. */
@Composable
fun OAuthCallbackScreen(
    onDone: () -> Unit,
    viewModel: OAuthCallbackViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (val state = uiState) {
                is OAuthCallbackUiState.Saving -> {
                    CircularProgressIndicator(modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(20.dp))
                    Text("Linking your mailbox…", style = MaterialTheme.typography.titleMedium)
                }
                is OAuthCallbackUiState.Success -> {
                    var popped by remember { mutableStateOf(false) }
                    val pop by animateFloatAsState(
                        targetValue = if (popped) 1f else 0.4f,
                        animationSpec = tween(durationMillis = 450),
                        label = "successPop",
                    )
                    LaunchedEffect(Unit) { popped = true }
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(64.dp)
                            .graphicsLayer {
                                scaleX = pop
                                scaleY = pop
                                alpha = pop
                            },
                    )
                    Spacer(Modifier.height(20.dp))
                    Text("Mailbox linked!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.email,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(28.dp))
                    Button(onClick = onDone, modifier = Modifier.size(width = 200.dp, height = 50.dp)) {
                        Text("Done")
                    }
                }
                is OAuthCallbackUiState.Error -> {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.height(20.dp))
                    Text("Couldn't link mailbox", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(28.dp))
                    OutlinedButton(onClick = onDone, modifier = Modifier.size(width = 200.dp, height = 50.dp)) {
                        Text("Back")
                    }
                }
            }
        }
    }
}
