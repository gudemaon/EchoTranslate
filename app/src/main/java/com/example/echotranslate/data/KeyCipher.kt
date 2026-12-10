package com.example.echotranslate.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用 Android Keystore（AES-256-GCM）加密、解密 API Key 等敏感字段。
 * 密文格式："enc1:" + Base64(IV || 密文)。密钥材料由系统生成并托管，
 * 应用代码中不出现任何明文密钥。
 */
class KeyCipher {

    /** 判断一个已存储的值是否为密文（带 enc1: 前缀）。 */
    fun isEncrypted(stored: String): Boolean = stored.startsWith(ENCRYPTED_PREFIX)

    /** 加密明文，返回 "enc1:<base64>"。空字符串原样返回。
     *  IV 由 Keystore 在加密时生成：新版系统（Keystore2）拒绝调用方自带 IV
     *  （"Caller-provided IV not permitted"，API 37 设备已复现），
     *  因此用 cipher.getIV() 取回 Keystore 生成的 IV，密文格式不变。 */
    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv ?: throw IllegalStateException("Keystore 未生成 IV")
            val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            ENCRYPTED_PREFIX + Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
        } catch (e: GeneralSecurityException) {
            throw IllegalStateException("Keystore 加密失败：${e.message}", e)
        }
    }

    /**
     * 解密密文。无 enc1: 前缀的值视为旧版明文，原样返回；
     * 解密失败（如密钥材料丢失）返回 null，由调用方按空值处理。
     */
    fun decrypt(stored: String): String? {
        if (stored.isEmpty()) return ""
        if (!stored.startsWith(ENCRYPTED_PREFIX)) return stored
        return try {
            val raw = Base64.decode(stored.removePrefix(ENCRYPTED_PREFIX), Base64.NO_WRAP)
            if (raw.size <= IV_LENGTH) return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(128, raw.copyOfRange(0, IV_LENGTH))
            )
            String(cipher.doFinal(raw.copyOfRange(IV_LENGTH, raw.size)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** 获取 Keystore 中的 AES 密钥，不存在则创建。 */
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        // 官方规范：双参数 getInstance(算法, provider)。单参数重载会把
        // "AndroidKeyStore" 当作算法名查找 → NoSuchAlgorithmException
        // （本次修复的根因，API 37 设备 Logcat 已复现）。
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "echotranslate_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val ENCRYPTED_PREFIX = "enc1:"
        const val IV_LENGTH = 12
    }
}