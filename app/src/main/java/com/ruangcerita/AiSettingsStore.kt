package com.ruangcerita

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AiSettingsStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "custom-ai"))

    fun read(): AiConfig? = profiles().connection

    fun profiles(): AiProfiles = synchronized(lock) { readProfiles() }

    private fun readProfiles(): AiProfiles {
        val encrypted = try {
            file.readFully()
        } catch (_: java.io.FileNotFoundException) {
            return AiProfiles()
        }
        require(encrypted.size > ivBytes)
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(create = false),
            GCMParameterSpec(128, encrypted, 0, ivBytes))
        return AiProfiles.decode(cipher.doFinal(encrypted, ivBytes, encrypted.size - ivBytes).decodeToString())
    }

    fun save(config: AiConfig) = synchronized(lock) {
        val contents = readProfiles().activate(config).encode()
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey(create = true))
        check(cipher.iv.size == ivBytes)
        val encrypted = cipher.iv + cipher.doFinal(contents.encodeToByteArray())
        val output = file.startWrite()
        try {
            output.write(encrypted)
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
        val saved = readProfiles().connection
        check(saved != null && saved.provider == config.provider && saved.address == config.address &&
            saved.model == config.model && saved.apiKey == config.apiKey)
    }

    private fun encryptionKey(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    private companion object {
        const val keyAlias = "ruangcerita.custom-ai"
        const val transformation = "AES/GCM/NoPadding"
        const val ivBytes = 12
        val lock = Any()
    }
}
