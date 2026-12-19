package br.com.gdantas.watch;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Account token only. Code, email, printer identifiers and reports stay out of storage. */
final class Session {
    private static final String ALIAS = "3dantas.bambu.v1";
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("watch", Context.MODE_PRIVATE);
    }
    static boolean exists(Context c) { return prefs(c).contains("ciphertext"); }
    private static KeyStore store() throws Exception {
        KeyStore s = KeyStore.getInstance("AndroidKeyStore");
        s.load(null);
        return s;
    }
    static synchronized void save(Context c, String token) throws Exception {
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, g.generateKey());
        byte[] data = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        if (!prefs(c).edit().putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("ciphertext", Base64.encodeToString(data, Base64.NO_WRAP)).commit())
            throw new IOException("Falha ao salvar a sessão.");
    }
    static synchronized String read(Context c) throws Exception {
        SecretKey key = (SecretKey) store().getKey(ALIAS, null);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128,
            Base64.decode(prefs(c).getString("iv",""), Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(
            prefs(c).getString("ciphertext",""), Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
    static synchronized void clear(Context c) {
        prefs(c).edit().clear().apply();
        try { store().deleteEntry(ALIAS); } catch (Exception ignored) { /* Ciphertext removed. */ }
    }
}
