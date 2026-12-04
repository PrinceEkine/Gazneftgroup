package com.gazneftgroup.mail.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gazneftgroup.mail.data.auth.AuthRepository
import com.gazneftgroup.mail.data.auth.DeleteAccountOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class PrivacyUiState(
    val isExporting: Boolean = false,
    val isDeleting: Boolean = false,
    val isSavingName: Boolean = false,
    val error: String? = null,
    val info: String? = null,
)

/** Data-subject rights: export my data, edit my name, delete my account. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PrivacyUiState())
    val uiState: StateFlow<PrivacyUiState> = _uiState.asStateFlow()

    private val _shareExport = Channel<Uri>(Channel.BUFFERED)
    val shareExport = _shareExport.receiveAsFlow()

    private val _accountDeleted = Channel<Unit>(Channel.BUFFERED)
    val accountDeleted = _accountDeleted.receiveAsFlow()

    fun clearMessage() {
        _uiState.update { it.copy(error = null, info = null) }
    }

    fun exportData() {
        if (_uiState.value.isExporting) return
        _uiState.update { it.copy(isExporting = true, error = null, info = null) }
        viewModelScope.launch {
            runCatching {
                val json = authRepository.exportUserDataJson()
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, "gnmail-my-data.json")
                file.writeText(json)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.onSuccess { uri ->
                _uiState.update { it.copy(isExporting = false) }
                _shareExport.send(uri)
            }.onFailure { e ->
                _uiState.update {
                    it.copy(isExporting = false, error = e.message ?: "Couldn't export your data.")
                }
            }
        }
    }

    fun saveDisplayName(name: String) {
        if (name.isBlank() || _uiState.value.isSavingName) return
        _uiState.update { it.copy(isSavingName = true, error = null, info = null) }
        viewModelScope.launch {
            runCatching { authRepository.updateDisplayName(name) }
                .onSuccess {
                    _uiState.update { it.copy(isSavingName = false, info = "Name updated.") }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(isSavingName = false, error = e.message ?: "Couldn't update your name.")
                    }
                }
        }
    }

    fun deleteAccount() {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(isDeleting = true, error = null, info = null) }
        viewModelScope.launch {
            runCatching { authRepository.deleteAllUserData() }
                .onSuccess { outcome ->
                    when (outcome) {
                        is DeleteAccountOutcome.Deleted -> _accountDeleted.send(Unit)
                        is DeleteAccountOutcome.DataDeletedLoginExpired -> {
                            _uiState.update {
                                it.copy(
                                    isDeleting = false,
                                    info = "Your data is deleted. Sign in once more and retry to remove the login itself.",
                                )
                            }
                            _accountDeleted.send(Unit)
                        }
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(isDeleting = false, error = e.message ?: "Couldn't delete your account.")
                    }
                }
        }
    }

    fun shareIntent(uri: Uri): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
}
