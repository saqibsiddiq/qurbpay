package qurbpay.app.simulation

import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import java.security.Key
import java.security.KeyStore
import javax.crypto.spec.SecretKeySpec

/** Keeps the lab keys in Android Keystore. Each key can be used in one direction only. */
class SimulationKeys(private val name: String) {
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    val toBank: Key? get() = store.getKey("$name-to-bank", null)
    val toPhone: Key? get() = store.getKey("$name-to-phone", null)

    fun import(toBank: ByteArray, toPhone: ByteArray) {
        import("$name-to-bank", toBank, KeyProperties.PURPOSE_ENCRYPT)
        import("$name-to-phone", toPhone, KeyProperties.PURPOSE_DECRYPT)
    }

    fun delete() {
        store.deleteEntry("$name-to-bank")
        store.deleteEntry("$name-to-phone")
    }

    private fun import(alias: String, key: ByteArray, purpose: Int) {
        require(key.size == 32) { "key must be 32 bytes" }
        val protection = KeyProtection.Builder(purpose)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        store.setEntry(alias, KeyStore.SecretKeyEntry(SecretKeySpec(key, "AES")), protection)
    }
}
