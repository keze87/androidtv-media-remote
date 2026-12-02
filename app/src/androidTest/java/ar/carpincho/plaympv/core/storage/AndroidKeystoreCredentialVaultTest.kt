/**
 * AndroidKeystoreCredentialVaultTest.kt — Pruebas instrumentadas reales sobre Android Keystore.
 *
 * Verifica cifrado/descifrado AES-GCM, detección de payload corrupto, manejo de clave eliminada
 * sin regeneración silenciosa y borrado de `SharedPreferences` heredado.
 */
package ar.carpincho.plaympv.core.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class AndroidKeystoreCredentialVaultTest {
    @Test
    fun cifrarDescifrarPayloadCorruptoYClaveEliminada() {
        val alias = "carpincho_test_vault_${System.currentTimeMillis()}"
        val vault = AndroidKeystoreCredentialVault(keyAlias = alias)

        val enc = vault.encrypt("carp1nch0_@uth_#2026")
        assertTrue(enc is VaultResult.Ok)
        val cipherText = (enc as VaultResult.Ok).value

        val dec = vault.decrypt(cipherText)
        assertEquals(VaultResult.Ok("carp1nch0_@uth_#2026"), dec)

        // Payload corrupto -> ClaveInvalida
        val corrupto = vault.decrypt("v1:invalid_base64:@@@@")
        assertTrue(corrupto is VaultResult.ClaveInvalida)

        // Clave eliminada de AndroidKeyStore -> ClaveInvalida (sin regenerar ni devolver Ok)
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        ks.deleteEntry(alias)
        val sinClave = vault.decrypt(cipherText)
        assertTrue(sinClave is VaultResult.ClaveInvalida)
    }

    @Test
    fun limpiarLegacySharedPrefsBorraElArchivoViejo() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val legacyName = "carpincho_plaympv_prefs"
        ctx
            .getSharedPreferences(legacyName, Context.MODE_PRIVATE)
            .edit()
            .putString("legacy", "valor")
            .commit()

        val prefsFile = File(ctx.applicationInfo.dataDir, "shared_prefs/$legacyName.xml")
        assertTrue(prefsFile.exists())

        DataStoreAppPreferences.limpiarLegacySharedPrefs(ctx)
        assertFalse(prefsFile.exists())
    }
}
