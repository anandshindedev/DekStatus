package com.demo.keyvaultencryption

import com.azure.identity.DefaultAzureCredentialBuilder
import com.azure.security.keyvault.keys.cryptography.CryptographyClientBuilder
import com.azure.security.keyvault.keys.cryptography.models.KeyWrapAlgorithm
import com.azure.security.keyvault.secrets.SecretClientBuilder
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.Base64
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

data class WrappedDekPayload(val wrappedDek: String, val kekId: String)

@Component
class DekProvider() {
    private val log = LoggerFactory.getLogger(javaClass)
    private val lock = ReentrantReadWriteLock()
    private var dekBytes: ByteArray? = null

    private val mapper = jacksonObjectMapper()
    private val kvUrl = "https://akv-test-app.vault.azure.net/"
    private val secretName = "wrapped-dek"
    private val managedIdentityClientId = "5dadb95f-cba2-4f7c-94fe-4ae422de24e6" // optional if using user-assigned MI

    private val credential = DefaultAzureCredentialBuilder().managedIdentityClientId(managedIdentityClientId).build()

    private val secretClient = SecretClientBuilder()
        .vaultUrl(kvUrl)
        .credential(credential)
        .buildClient()

    /**
     * Public accessor for the DEK. Callers hold a read lock implicitly (via read{}).
     */
    fun getDek(): ByteArray {
        return lock.read {
            dekBytes ?: throw IllegalStateException("DEK not initialized")
        }
    }

    /**
     * Initializes (or refreshes) the DEK: fetch secret from Key Vault, unwrap using KEK, store bytes in-memory.
     * This method acquires write lock briefly to swap DEK safely.
     */
    fun refreshDek(): Boolean {
        try {
            log.info("Refreshing DEK from Key Vault...")
            val secretValue = secretClient.getSecret(secretName).value
            val payload: WrappedDekPayload = mapper.readValue(secretValue)
            val wrappedDekBytes = Base64.getDecoder().decode(payload.wrappedDek)
            val kekId = payload.kekId

            // build CryptographyClient for the specific key version (kekId)
            val cryptoClient = CryptographyClientBuilder()
                .keyIdentifier(kekId)
                .credential(credential)
                .buildClient()

            // unwrap: returns UnwrapResult with key bytes
            val unwrapResult = cryptoClient.unwrapKey(KeyWrapAlgorithm.RSA_OAEP_256, wrappedDekBytes)
            val unwrappedDek = unwrapResult.key // byte[] of master/dek

            lock.write {
                dekBytes = unwrappedDek
            }
            log.info("DEK refreshed successfully (length=${unwrappedDek.size} bytes).")
            return true
        } catch (ex: Exception) {
            log.error("Failed to refresh DEK: ${ex.message}", ex)
            return false
        }
    }
}