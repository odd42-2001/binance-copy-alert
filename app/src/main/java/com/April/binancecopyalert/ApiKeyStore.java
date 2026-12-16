package com.April.binancecopyalert;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 币安 API Key / Secret 的本机保存：用 Android Keystore 里的 AES-256-GCM 密钥加密，
 * 磁盘上只有密文；密钥不可导出，卸载应用即失效。
 *
 * 约定：
 * - 只允许「合约交易」权限，绝不要开「提现」；
 * - 明文只在内存里存在，界面显示一律打码，日志与本类都不会写出明文。
 */
final class ApiKeyStore {
    static final String PREFS = CopyWatchService.PREFS;
    /** 真实盘槽位沿用旧名字，升级后老用户的 Key 不会丢。 */
    private static final String SLOT_KEY = "api_key_enc";
    private static final String SLOT_SECRET = "api_secret_enc";
    private static final String ALIAS = "bca_api_key_v1";

    /** 三种环境的 Key 分开存，避免把测试网 / 模拟交易的 Key 带到真实下单里。 */
    private static String slotKey(int env) {
        String suffix = ApiEnvironment.slotSuffix(env);
        return suffix.isEmpty() ? SLOT_KEY : "api_key" + suffix + "_enc";
    }
    private static String slotSecret(int env) {
        String suffix = ApiEnvironment.slotSuffix(env);
        return suffix.isEmpty() ? SLOT_SECRET : "api_secret" + suffix + "_enc";
    }

    private ApiKeyStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean hasKeys(Context context, int env) {
        return !apiKey(context, env).isEmpty() && !secret(context, env).isEmpty();
    }

    static void save(Context context, String apiKey, String secret, int env) throws Exception {
        prefs(context).edit()
            .putString(slotKey(env), encrypt(apiKey.trim()))
            .putString(slotSecret(env), encrypt(secret.trim()))
            .apply();
    }

    /** 只清除某个环境的 Key / Secret，其他环境已保存的凭据保持不动。 */
    static void clear(Context context, int env) {
        prefs(context).edit().remove(slotKey(env)).remove(slotSecret(env)).apply();
    }

    /** 清除全部三个环境的 Key / Secret（仅在明确要求全部清空时使用）。 */
    static void clear(Context context) {
        prefs(context).edit().remove(SLOT_KEY).remove(SLOT_SECRET)
            .remove("api_key_test_enc").remove("api_secret_test_enc")
            .remove("api_key_demo_enc").remove("api_secret_demo_enc").apply();
    }

    static String apiKey(Context context, int env) {
        return read(context, slotKey(env));
    }

    static String secret(Context context, int env) {
        return read(context, slotSecret(env));
    }

    /** 兼容旧调用：boolean 只表示「是否测试网」。 */
    static boolean hasKeys(Context context, boolean testnet) {
        return hasKeys(context, ApiEnvironment.fromLegacy(testnet));
    }

    static void save(Context context, String apiKey, String secret, boolean testnet) throws Exception {
        save(context, apiKey, secret, ApiEnvironment.fromLegacy(testnet));
    }

    static String apiKey(Context context, boolean testnet) {
        return apiKey(context, ApiEnvironment.fromLegacy(testnet));
    }

    static String secret(Context context, boolean testnet) {
        return secret(context, ApiEnvironment.fromLegacy(testnet));
    }

    /** 界面上只显示前 4 后 4，避免整串泄露到截图里。 */
    static String masked(Context context, int env) {
        String key = apiKey(context, env);
        if (key.isEmpty()) return "未填写";
        if (key.length() <= 10) return "已保存";
        return key.substring(0, 4) + "…" + key.substring(key.length() - 4);
    }

    static String masked(Context context, boolean testnet) {
        String key = apiKey(context, testnet);
        if (key.isEmpty()) return "未填写";
        if (key.length() <= 10) return "已保存";
        return key.substring(0, 4) + "…" + key.substring(key.length() - 4);
    }

    private static String read(Context context, String slot) {
        String stored = prefs(context).getString(slot, "");
        if (stored == null || stored.isEmpty()) return "";
        try {
            return decrypt(stored);
        } catch (Exception failure) {
            // 换机、清数据或密钥失效时密文读不出来：当作未填写，让用户重新填。
            return "";
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        KeyStore.Entry entry = store.getEntry(ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
        return generator.generateKey();
    }

    static String encrypt(String plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = cipher.getIV();
        byte[] data = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[iv.length + data.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(data, 0, combined, iv.length, data.length);
        return Base64.encodeToString(combined, Base64.NO_WRAP);
    }

    static String decrypt(String stored) throws Exception {
        byte[] combined = Base64.decode(stored, Base64.NO_WRAP);
        if (combined.length < 13) throw new IllegalStateException("密文过短");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, combined, 0, 12));
        byte[] plain = cipher.doFinal(combined, 12, combined.length - 12);
        return new String(plain, StandardCharsets.UTF_8);
    }
}
