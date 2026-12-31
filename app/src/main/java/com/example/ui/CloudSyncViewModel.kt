package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.CloudClipboardItem
import com.example.data.cloud.CloudKeyboardSettings
import com.example.data.cloud.CloudLearnedWord
import com.example.data.cloud.CloudSyncRepository
import com.example.data.preferences.KeyboardSettings
import com.example.data.repository.KeyboardRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class CloudSyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long? = null,
    val lastMessage: String? = null,
    val errorMessage: String? = null
)

class CloudSyncViewModel(
    private val cloudRepository: CloudSyncRepository,
    private val localRepository: KeyboardRepository,
    private val currentUserId: String
) : ViewModel() {

    val cloudSettingsState: StateFlow<CloudUiState<CloudKeyboardSettings?>> =
        cloudRepository.observeCloudSettings(currentUserId)
            .map<CloudKeyboardSettings?, CloudUiState<CloudKeyboardSettings?>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud settings", rootError)
                emit(CloudUiState.Error(rootError.message ?: "تعذر قراءة الإعدادات السحابية"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    val cloudClipboardState: StateFlow<CloudUiState<List<CloudClipboardItem>>> =
        cloudRepository.observeCloudClipboard(currentUserId)
            .map<List<CloudClipboardItem>, CloudUiState<List<CloudClipboardItem>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud clipboard", rootError)
                emit(CloudUiState.Error(rootError.message ?: "تعذر قراءة سجل الحافظة السحابية"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    val cloudLearnedWordsState: StateFlow<CloudUiState<List<CloudLearnedWord>>> =
        cloudRepository.observeCloudLearnedWords(currentUserId)
            .map<List<CloudLearnedWord>, CloudUiState<List<CloudLearnedWord>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud learned words", rootError)
                emit(CloudUiState.Error(rootError.message ?: "تعذر قراءة الكلمات المتعلّمة السحابية"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    private val _syncStatus = MutableStateFlow(CloudSyncStatus())
    val syncStatus: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    @Volatile
    private var isApplyingRemote = false
    @Volatile
    private var lastUploadedSettingsSnapshot: KeyboardSettings? = null
    @Volatile
    private var initialBootstrapDone = false
    @Volatile
    private var lastLocalEditAtMs = 0L
    private val pendingLocalUploads = AtomicInteger(0)

    init {
        bootstrapSync()
        observeLocalChangesForAutoUpload()
        observeRemoteChangesForAutoApply()
    }

    private fun bootstrapSync() {
        viewModelScope.launch {
            _syncStatus.value = _syncStatus.value.copy(isSyncing = true, errorMessage = null)
            val localBeforeFetch = localRepository.settingsFlow.first()
            val remoteSettingsRes = cloudRepository.fetchCloudSettings(currentUserId)
            val remoteClipboardRes = cloudRepository.fetchCloudClipboard(currentUserId)
            val remoteLearnedRes = cloudRepository.fetchCloudLearnedWords(currentUserId)

            remoteSettingsRes.onSuccess { remote ->
                val localAfterFetch = localRepository.settingsFlow.first()
                if (localAfterFetch != localBeforeFetch) {
                    // User already toggled settings while bootstrap was in flight; preserve and upload local changes
                    lastLocalEditAtMs = System.currentTimeMillis()
                    lastUploadedSettingsSnapshot = localAfterFetch
                    cloudRepository.saveCloudSettings(currentUserId, localAfterFetch)
                } else if (remote != null) {
                    applyRemoteSettingsLocally(remote)
                } else {
                    lastUploadedSettingsSnapshot = localAfterFetch
                    cloudRepository.saveCloudSettings(currentUserId, localAfterFetch)
                }
            }.onFailure { err ->
                _syncStatus.value = _syncStatus.value.copy(
                    isSyncing = false,
                    errorMessage = err.localizedMessage ?: "تعذر مزامنة الإعدادات"
                )
            }

            remoteClipboardRes.onSuccess { remoteClips ->
                if (remoteClips.isNotEmpty()) {
                    localRepository.mergeRemoteClipboardItems(remoteClips.map { it.toLocalEntity() })
                }
                val localClips = localRepository.clipboardItems.first()
                if (localClips.isNotEmpty()) {
                    cloudRepository.pushAllClipboardItems(currentUserId, localClips)
                }
            }.onFailure { err ->
                _syncStatus.value = _syncStatus.value.copy(
                    isSyncing = false,
                    errorMessage = err.localizedMessage ?: "تعذر مزامنة الحافظة"
                )
            }

            remoteLearnedRes.onSuccess { remoteWords ->
                if (remoteWords.isNotEmpty()) {
                    localRepository.mergeRemoteLearnedWords(remoteWords.map { it.toLocalEntity() })
                }
                val localLearned = localRepository.getLearnedWordsSnapshot()
                if (localLearned.isNotEmpty()) {
                    cloudRepository.pushAllLearnedWords(currentUserId, localLearned)
                }
            }.onFailure { err ->
                _syncStatus.value = _syncStatus.value.copy(
                    isSyncing = false,
                    errorMessage = err.localizedMessage ?: "تعذر مزامنة الكلمات المتعلّمة"
                )
            }

            initialBootstrapDone = true
            _syncStatus.value = _syncStatus.value.copy(
                isSyncing = false,
                lastSyncedAtMs = System.currentTimeMillis(),
                lastMessage = "تمت المزامنة السحابية"
            )
        }
    }

    private fun observeLocalChangesForAutoUpload() {
        viewModelScope.launch {
            localRepository.settingsFlow.collectLatest { local ->
                if (!initialBootstrapDone || isApplyingRemote) return@collectLatest
                if (lastUploadedSettingsSnapshot == local) return@collectLatest
                lastLocalEditAtMs = System.currentTimeMillis()
                // Debounce rapid switch toggling so intermediate writes never race with remote snapshots
                delay(300L)
                if (isApplyingRemote || lastUploadedSettingsSnapshot == local) return@collectLatest
                pendingLocalUploads.incrementAndGet()
                try {
                    lastLocalEditAtMs = System.currentTimeMillis()
                    lastUploadedSettingsSnapshot = local
                    cloudRepository.saveCloudSettings(currentUserId, local)
                        .onSuccess {
                            lastLocalEditAtMs = System.currentTimeMillis()
                            _syncStatus.value = _syncStatus.value.copy(
                                lastSyncedAtMs = System.currentTimeMillis(),
                                errorMessage = null
                            )
                        }
                        .onFailure { err ->
                            _syncStatus.value = _syncStatus.value.copy(
                                errorMessage = err.localizedMessage ?: "فشل رفع الإعدادات"
                            )
                        }
                } finally {
                    pendingLocalUploads.decrementAndGet()
                }
            }
        }
    }

    private fun observeRemoteChangesForAutoApply() {
        viewModelScope.launch {
            cloudSettingsState.collect { state ->
                if (!initialBootstrapDone) return@collect
                if (state is CloudUiState.Success && state.data != null) {
                    // Never let an echo of our own write overwrite a freshly toggled local switch
                    val inEchoWindow = pendingLocalUploads.get() > 0 ||
                        (System.currentTimeMillis() - lastLocalEditAtMs) < LOCAL_ECHO_GUARD_MS
                    if (inEchoWindow) return@collect
                    applyRemoteSettingsLocally(state.data)
                }
            }
        }
        viewModelScope.launch {
            cloudClipboardState.collect { state ->
                if (!initialBootstrapDone) return@collect
                if (state is CloudUiState.Success && state.data.isNotEmpty()) {
                    localRepository.mergeRemoteClipboardItems(state.data.map { it.toLocalEntity() })
                }
            }
        }
        viewModelScope.launch {
            cloudLearnedWordsState.collect { state ->
                if (!initialBootstrapDone) return@collect
                if (state is CloudUiState.Success && state.data.isNotEmpty()) {
                    localRepository.mergeRemoteLearnedWords(state.data.map { it.toLocalEntity() })
                }
            }
        }
    }

    private suspend fun applyRemoteSettingsLocally(remote: CloudKeyboardSettings) {
        val currentLocal = localRepository.settingsFlow.first()
        val mapped = remote.toLocalSettings(currentLocal)
        if (mapped == currentLocal) {
            lastUploadedSettingsSnapshot = currentLocal
            return
        }
        isApplyingRemote = true
        try {
            lastUploadedSettingsSnapshot = mapped
            localRepository.applyCloudSettings(mapped)
        } finally {
            isApplyingRemote = false
        }
    }

    fun backupNow(onDone: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            _syncStatus.value = _syncStatus.value.copy(isSyncing = true, errorMessage = null)
            val localSettings = localRepository.settingsFlow.first()
            val localClips = localRepository.clipboardItems.first()
            val localLearned = localRepository.getLearnedWordsSnapshot()

            pendingLocalUploads.incrementAndGet()
            lastLocalEditAtMs = System.currentTimeMillis()
            val sRes = try {
                cloudRepository.saveCloudSettings(currentUserId, localSettings)
            } finally {
                lastLocalEditAtMs = System.currentTimeMillis()
                pendingLocalUploads.decrementAndGet()
            }
            val cRes = cloudRepository.pushAllClipboardItems(currentUserId, localClips)
            val lRes = cloudRepository.pushAllLearnedWords(currentUserId, localLearned)

            if (sRes.isSuccess && cRes.isSuccess && lRes.isSuccess) {
                lastUploadedSettingsSnapshot = localSettings
                val syncedLearned = lRes.getOrDefault(localLearned.size)
                _syncStatus.value = CloudSyncStatus(
                    isSyncing = false,
                    lastSyncedAtMs = System.currentTimeMillis(),
                    lastMessage = "تم حفظ الإعدادات والحافظة (${localClips.size}) والكلمات المتعلّمة ($syncedLearned) سحابياً"
                )
                onDone(Result.success(Unit))
            } else {
                val err = sRes.exceptionOrNull() ?: cRes.exceptionOrNull() ?: lRes.exceptionOrNull()
                    ?: Exception("فشل النسخ الاحتياطي السحابي")
                _syncStatus.value = _syncStatus.value.copy(
                    isSyncing = false,
                    errorMessage = err.localizedMessage ?: "فشل النسخ الاحتياطي السحابي"
                )
                onDone(Result.failure(err))
            }
        }
    }

    fun restoreNow(onDone: (Result<Int>) -> Unit = {}) {
        viewModelScope.launch {
            _syncStatus.value = _syncStatus.value.copy(isSyncing = true, errorMessage = null)
            val sRes = cloudRepository.fetchCloudSettings(currentUserId)
            val cRes = cloudRepository.fetchCloudClipboard(currentUserId)
            val lRes = cloudRepository.fetchCloudLearnedWords(currentUserId)

            sRes.onSuccess { remote ->
                if (remote != null) {
                    applyRemoteSettingsLocally(remote)
                }
            }

            var restoredClips = 0
            cRes.onSuccess { clips ->
                if (clips.isNotEmpty()) {
                    localRepository.mergeRemoteClipboardItems(clips.map { it.toLocalEntity() })
                    restoredClips = clips.size
                }
            }

            var restoredLearned = 0
            lRes.onSuccess { words ->
                if (words.isNotEmpty()) {
                    localRepository.mergeRemoteLearnedWords(words.map { it.toLocalEntity() })
                    restoredLearned = words.size
                }
            }

            val err = sRes.exceptionOrNull() ?: cRes.exceptionOrNull() ?: lRes.exceptionOrNull()
            if (err == null) {
                _syncStatus.value = CloudSyncStatus(
                    isSyncing = false,
                    lastSyncedAtMs = System.currentTimeMillis(),
                    lastMessage = "تمت استعادة الإعدادات والحافظة ($restoredClips) والكلمات المتعلّمة ($restoredLearned)"
                )
                onDone(Result.success(restoredClips + restoredLearned))
            } else {
                _syncStatus.value = _syncStatus.value.copy(
                    isSyncing = false,
                    errorMessage = err.localizedMessage ?: "تعذر الاستعادة من السحابة"
                )
                onDone(Result.failure(err))
            }
        }
    }

    fun syncClipboardUpsert(text: String, pinned: Boolean) {
        viewModelScope.launch {
            cloudRepository.upsertClipboardItem(currentUserId, text, pinned, System.currentTimeMillis())
        }
    }

    fun syncClipboardDelete(text: String) {
        viewModelScope.launch {
            cloudRepository.deleteClipboardItemByText(currentUserId, text)
        }
    }

    fun syncClipboardClearUnpinned() {
        viewModelScope.launch {
            cloudRepository.clearUnpinnedCloudClipboard(currentUserId)
        }
    }

    fun syncClipboardClearAll() {
        viewModelScope.launch {
            cloudRepository.clearAllCloudClipboard(currentUserId)
        }
    }

    fun syncClearLearnedWords() {
        viewModelScope.launch {
            cloudRepository.clearAllCloudLearnedWords(currentUserId)
        }
    }

    private companion object {
        const val TAG = "CloudSyncVM"
        const val LOCAL_ECHO_GUARD_MS = 3500L
    }
}
