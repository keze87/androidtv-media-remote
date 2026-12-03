/**
 * CredentialVault.kt — Cifrado de credenciales en reposo usando Android Keystore (AES-GCM).
 *
 * Protege usuarios y contraseñas de servidores antes de guardarlos en DataStore, devolviendo
 * resultados explícitos (`VaultResult.Ok`, `ClaveInvalida`, `Error`) para nunca fallar en silencio.
 *
 * Uso: usar `AndroidKeystoreCredentialVault()` en producción o un `CredentialVault` fake en tests.
 */
package ar.carpincho.plaympv.core.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import ar.carpincho.plaympv.core.network.CarpinchoLog
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed interface VaultResult {
    data class Ok(
        val value: String,
    ) : VaultResult

    data class ClaveInvalida(
        val cause: Throwable? = null,
    ) : VaultResult

    data class Error(
        val cause: Throwable? = null,
    ) : VaultResult
}

interface CredentialVault {
    fun encrypt(plainText: String): VaultResult

    fun decrypt(cipherText: String): VaultResult
}

class AndroidKeystoreCredentialVault(
    private val keyAlias: String = "carpincho_server_creds_v1",
) : CredentialVault {
    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "v1:"
        private const val GCM_TAG_BITS = 128
    }

    override fun encrypt(plainText: String): VaultResult {
        if (plainText.isEmpty()) return VaultResult.Ok("")
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, obtenerOGenerarClave())
            val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val encB64 =
                Base64.encodeToString(
                    cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)),
                    Base64.NO_WRAP,
                )
            VaultResult.Ok("$PREFIX$ivB64:$encB64")
        } catch (e: GeneralSecurityException) {
            CarpinchoLog.e("CredentialVault", "Error de seguridad cifrando credencial", e)
            VaultResult.Error(e)
        } catch (e: Exception) {
            CarpinchoLog.e("CredentialVault", "Error inesperado cifrando credencial", e)
            VaultResult.Error(e)
        }
    }

    override fun decrypt(cipherText: String): VaultResult {
        if (cipherText.isEmpty()) return VaultResult.Ok("")
        if (!cipherText.startsWith(PREFIX)) {
            CarpinchoLog.w("CredentialVault", "decrypt: prefijo inválido en payload")
            return VaultResult.ClaveInvalida()
        }
        return try {
            val payload = cipherText.removePrefix(PREFIX)
            val sep = payload.indexOf(':')
            if (sep <= 0) {
                CarpinchoLog.w("CredentialVault", "decrypt: separador IV inválido")
                return VaultResult.ClaveInvalida()
            }
            val iv = Base64.decode(payload.substring(0, sep), Base64.NO_WRAP)
            val encrypted = Base64.decode(payload.substring(sep + 1), Base64.NO_WRAP)
            val clave =
                obtenerClaveExistente() ?: run {
                    CarpinchoLog.w("CredentialVault", "decrypt: clave '$keyAlias' ausente en AndroidKeyStore")
                    return VaultResult.ClaveInvalida()
                }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(GCM_TAG_BITS, iv))
            VaultResult.Ok(String(cipher.doFinal(encrypted), Charsets.UTF_8))
        } catch (e: IllegalArgumentException) {
            CarpinchoLog.w("CredentialVault", "Payload cifrado corrupto", e)
            VaultResult.ClaveInvalida(e)
        } catch (e: AEADBadTagException) {
            CarpinchoLog.w("CredentialVault", "Clave inválida o payload alterado", e)
            VaultResult.ClaveInvalida(e)
        } catch (e: GeneralSecurityException) {
            CarpinchoLog.e("CredentialVault", "Error de seguridad descifrando credencial", e)
            VaultResult.Error(e)
        } catch (e: Exception) {
            CarpinchoLog.e("CredentialVault", "Error inesperado descifrando credencial", e)
            VaultResult.Error(e)
        }
    }

    private fun obtenerClaveExistente(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(keyAlias, null) as? SecretKey
    }

    private fun obtenerOGenerarClave(): SecretKey {
        obtenerClaveExistente()?.let { return it }

        CarpinchoLog.d("CredentialVault", "Generando nueva clave AES-GCM en AndroidKeyStore (alias=$keyAlias)")

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec
                .Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }
}
