package io.github.xheisenbugx.grandmentor.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The mentor's Claude settings. [model] `null` = the backend default ([MentorKeyStore.DEFAULT_MODEL]). */
@Serializable
data class MentorConfig(val key: String, val model: String? = null) {
    // Never print the key (logs, crash reports, test output).
    override fun toString(): String = "MentorConfig(key=${MentorKeyStore.masked(key)}, model=$model)"
}

/** Encrypts small secrets. AES-GCM: [decrypt] fails on any change to the blob. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

/**
 * AES-256-GCM with a key from [keyProvider]. Blob = `version(1) | ivLength(1) | iv | ciphertext+tag`.
 * The IV is chosen by the cipher (random, as Android Keystore requires); [aad] binds the blob to
 * its purpose.
 */
open class AesGcmCipher(private val keyProvider: () -> SecretKey, private val aad: ByteArray = AAD) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, keyProvider())
        c.updateAAD(aad)
        val ct = c.doFinal(plain)
        val iv = c.iv
        return ByteBuffer.allocate(2 + iv.size + ct.size).put(VERSION).put(iv.size.toByte()).put(iv).put(ct).array()
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size > 2 && blob[0] == VERSION) { "unknown format" }
        val ivLen = blob[1].toInt() and 0xff
        require(ivLen in 12..16 && blob.size > 2 + ivLen + 16) { "truncated" }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(128, blob, 2, ivLen))
        c.updateAAD(aad)
        return c.doFinal(blob, 2 + ivLen, blob.size - 2 - ivLen)
    }

    companion object {
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val VERSION: Byte = 1
        private val AAD = "grandmentor.mentor.v1".toByteArray()
    }
}

/** [AesGcmCipher] with a non-exportable AES-256 key in the Android Keystore (no user auth needed). */
class KeystoreCipher(alias: String = ALIAS) : AesGcmCipher({ keystoreKey(alias) }) {
    companion object {
        const val ALIAS = "gm.mentor.v1"
        private const val PROVIDER = "AndroidKeyStore"

        @Synchronized
        private fun keystoreKey(alias: String): SecretKey {
            val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
            (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            gen.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return gen.generateKey()
        }
    }
}

/**
 * The user's Claude API key (and optional model) for the mentor, encrypted at rest in [file]
 * with [cipher]. On a device: [forDevice] (Keystore key, file in `noBackupFilesDir`, so Android
 * backups and device transfers never carry it). Blocking file + crypto work: call off the main
 * thread. The key is never logged; show it with [masked].
 */
class MentorKeyStore(private val file: File, private val cipher: SecretCipher) {

    /** The saved settings, or `null` when none are saved or the file can't be decrypted. */
    @Synchronized
    fun load(): MentorConfig? {
        if (!file.isFile) return null
        return runCatching {
            val cfg = GmJson.decodeFromString(MentorConfig.serializer(), cipher.decrypt(file.readBytes()).decodeToString())
            cfg.takeIf { isValidKey(it.key) }?.let { it.copy(model = normalizeModel(it.model)) }
        }.getOrNull()
    }

    /** Saves [key] (trimmed) and [model] (blank = default). Throws [IllegalArgumentException] for a malformed key. */
    @Synchronized
    fun save(key: String, model: String?): MentorConfig {
        val k = key.trim()
        require(isValidKey(k)) { "invalid key" }
        val cfg = MentorConfig(k, normalizeModel(model))
        val blob = cipher.encrypt(GmJson.encodeToString(MentorConfig.serializer(), cfg).encodeToByteArray())
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(file)) {
            file.writeBytes(blob)
            tmp.delete()
        }
        return cfg
    }

    @Synchronized
    fun clear() {
        file.delete()
        File(file.parentFile, file.name + ".tmp").delete()
    }

    companion object {
        /** gm-mentor's default model (crates/gm-mentor `DEFAULT_MODEL`). */
        const val DEFAULT_MODEL = "claude-opus-5-5"
        private const val MAX_KEY = 512
        private const val MAX_MODEL = 100

        fun forDevice(context: Context): MentorKeyStore =
            MentorKeyStore(File(context.noBackupFilesDir, "mentor.key"), KeystoreCipher())

        /** An HTTP-header-safe token: printable ASCII without spaces (what the API sends as `x-api-key`). */
        fun isValidKey(key: String): Boolean = key.length in 8..MAX_KEY && key.all { it in '!'..'~' }

        /** Blank → `null` (default model); otherwise trimmed, at most 100 printable characters. */
        fun normalizeModel(model: String?): String? =
            model?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_MODEL && it.all { c -> c in '!'..'~' } }

        /** `sk-ant-…abcd`: at most the first 7 characters and the last 4; short keys show only dots. */
        fun masked(key: String): String {
            val k = key.trim()
            if (k.length < 12) return "•".repeat(minOf(k.length, 8))
            return k.take(minOf(7, k.length - 8)) + "…" + k.takeLast(4)
        }
    }
}
