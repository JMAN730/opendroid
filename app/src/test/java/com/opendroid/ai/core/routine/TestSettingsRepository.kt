package com.opendroid.ai.core.routine

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.opendroid.ai.core.security.CredentialStoreResult
import com.opendroid.ai.core.security.ProviderCredentialId
import com.opendroid.ai.core.security.ProviderCredentialRecoveryState
import com.opendroid.ai.core.security.ProviderCredentialStore
import com.opendroid.ai.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.file.Files

internal fun testSettingsRepository(): SettingsRepository = SettingsRepository(
    dataStore = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        produceFile = {
            Files.createTempDirectory("opendroid-settings-test")
                .resolve("settings.preferences_pb")
                .toFile()
        }
    ),
    providerCredentialStore = TestCredentialStore(),
    runStartupMigration = false
)

private class TestCredentialStore : ProviderCredentialStore {
    override val recoveryState: StateFlow<ProviderCredentialRecoveryState> =
        MutableStateFlow(ProviderCredentialRecoveryState.Ready)

    override fun read(credential: ProviderCredentialId): CredentialStoreResult<String?> =
        CredentialStoreResult.Success(null)

    override fun readProviderApiKeys(): CredentialStoreResult<Map<String, String>> =
        CredentialStoreResult.Success(emptyMap())

    override fun write(credential: ProviderCredentialId, value: String): CredentialStoreResult<Unit> =
        CredentialStoreResult.Success(Unit)

    override fun remove(credential: ProviderCredentialId): CredentialStoreResult<Unit> =
        CredentialStoreResult.Success(Unit)

    override fun migrateLegacyCredentials(): CredentialStoreResult<Unit> =
        CredentialStoreResult.Success(Unit)

    override fun resetForReentry(): CredentialStoreResult<Unit> =
        CredentialStoreResult.Success(Unit)
}
