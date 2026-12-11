// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百零四批 · 模型 Key 加密存储：**AndroidKeyStore AES-GCM 加密实现**。
//
// 为什么不直接引 `androidx.security:security-crypto` 的 EncryptedSharedPreferences：
//   · 第二百一十六批立下的红线「不引新加密库」（该库自述进入维护模式）；
//   · 仓里已有同款自研先例 `baopu/mcp/McpTokenStoreAndroid.kt::McpKeystoreCipher`——
//     AndroidKeyStore 不可导出 AES-256 密钥 + 每条值随机 IV 的 GCM 认证加密，
//     语义与 EncryptedSharedPreferences 等价，只是不依赖那个库；
//   · `minSdk = 36` 原本就支持这套 API（Keystore ≥23、GCM ≥21），**不抬最小 SDK**。
//
// 与 MCP token 用**不同的密钥别名**：一个账号两处凭据，密钥隔离 ⇒ 一处泄露不牵连另一处。
//
// 红线：密钥不可导出、不进 APK/代码；明文只在内存里存在一瞬；密文里搜不到 Key 原文；
// 本文件**不打印、不 toString 任何明文或密文**，失败只以异常上抛，由调用层兜。
package com.example.zhengdao.baopu

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 一格文本的加密/解密（薄壳）。
 *
 * 不是 `object`：JVM 单测用**内存假件**跑迁移与加解密往返（真实现碰 AndroidKeyStore，
 * android.jar 是 stub）；生产实现 [AndroidProviderKeyCipher] 只做「拿密钥→加/解密→base64」，
 * 任何分支错误都以异常上抛。判定逻辑一行都不在这里（都在 [ProviderKeyMigration]）。
 */
internal interface ProviderKeyCipher {
    fun encrypt(plain: String): String
    fun decrypt(blob: String): String
}

/** Android 生产实现：AndroidKeyStore 里一把不可导出的 AES-256-GCM 密钥。 */
internal class AndroidProviderKeyCipher : ProviderKeyCipher {

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                // 随机 IV（GCM 复用 IV 会直接毁掉认证加密的安全性），显式写死防回退。
                .setRandomizedEncryptionRequired(true)
                // 后台工具链也会取 Key 出请求，不能每次弹生物识别。
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return gen.generateKey()
    }

    /**
     * 值格式：`base64(iv ‖ 密文 ‖ tag)`（GCM 的 128-bit tag 由 JCE 追加在密文尾部）。
     * 每次加密都换新 IV ⇒ 同一 Key 明文两次写盘得到不同密文，SQLite/SP 里搜不到原文。
     */
    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        val out = ByteArray(iv.size + ct.size)
        iv.copyInto(out, 0)
        ct.copyInto(out, iv.size)
        return Base64.getEncoder().encodeToString(out)
    }

    override fun decrypt(blob: String): String {
        val all = Base64.getDecoder().decode(blob)
        require(all.size > IV_BYTES) { "密文过短" }
        val iv = all.copyOfRange(0, IV_BYTES)
        val ct = all.copyOfRange(IV_BYTES, all.size)
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return String(c.doFinal(ct), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        /** 与 MCP token 的 `zhengdao_mcp_token_v1` 分开：两处凭据、两把密钥。 */
        private const val ALIAS = "zhengdao_provider_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
