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
import com.gazneftgroup.mail.core.network.CompleteOAuthRequest
import com.gazneftgroup.mail.core.network.MailApi
import com.gazneftgroup.mail.data.account.OAuthResult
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

/**
 * Result of the OAuth round trip. The backend already stored the tokens
 * under the signed-in user before redirecting here, so this screen only
 * reports the outcome — the deep link carries no tokens and no state worth
 * forging (a fake "ok" link links nothing; the account list is the truth).
 */
/**
 * Finishes the OAuth round trip: redeems the deep link's claim code as the
 * signed-in user. The backend links the mailbox only if this user started
 * the flow, so a deep link fired by another app links nothing.
 */
@HiltViewModel
class OAuthCallbackViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val api: MailApi,
) : ViewModel() {

    private val _uiState = MutableStateFlow<OAuthCallbackUiState>(OAuthCallbackUiState.Saving)
    val uiState: StateFlow<OAuthCallbackUiState> = _uiState.asStateFlow()

    init {
        when (val result = OAuthResult.parse(
            status = savedStateHandle["status"],
            code = savedStateHandle["code"],
            email = savedStateHandle["email"],
            message = savedStateHandle["message"],
        )) {
            is OAuthResult.Failed -> _uiState.value = OAuthCallbackUiState.Error(result.message)
            is OAuthResult.Linked -> viewModelScope.launch {
                _uiState.value = try {
                    api.completeOAuth(CompleteOAuthRequest(result.code))
                    OAuthCallbackUiState.Success(result.email)
                } catch (e: retrofit2.HttpException) {
                    OAuthCallbackUiState.Error(
                        if (e.code() == 404) "This sign-in has expired or belongs to another account. Connect again."
                        else "Couldn't finish connecting that mailbox. Try again."
                    )
                } catch (e: Exception) {
                    OAuthCallbackUiState.Error("Can't reach GNmail. Check your connection and try again.")
                }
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
