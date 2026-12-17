package com.atakmap.android.icu.util;

import android.annotation.TargetApi;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import com.atakmap.coremap.log.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts secret settings (stream passwords, passphrases, camera URLs with a login)
 * before they go into SharedPreferences, with an AES-GCM key held in the Android
 * Keystore. The key never leaves the device's keystore, so a copied prefs file or an
 * exported {@code .pref} is useless elsewhere.
 *
 * <p>Stored values carry the {@link #PREFIX} marker. A value without it is plaintext —
 * typically provisioned by a {@code .pref} import — and is read as-is; {@link Prefs}
 * then re-saves it encrypted. If the keystore is unavailable (API &lt; 23, or a vendor
 * keystore fault) values are stored as before, in ATAK's private prefs, rather than
 * losing the setting.</p>
 */
final class SecretStore {

    private static final String TAG = "ICU.SecretStore";

    static final String PREFIX = "icuenc1:";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "icu_video_prefs_v1";
    private static final String TRANSFORM = "AES/GCM/NoPadding";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private SecretStore() {}

    static boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    /** Ciphertext for storage, or {@code plain} itself if it is empty or the keystore fails. */
    static String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return plain == null ? "" : plain;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return plain;
        try {
            Cipher c = Cipher.getInstance(TRANSFORM);
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return PREFIX + Base64.encodeToString(out, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.w(TAG, "keystore unavailable; secret stored unencrypted in ATAK's private prefs ("
                    + e.getClass().getSimpleName() + ")");
            return plain;
        }
    }

    /** Plaintext of a stored value: decrypts {@link #PREFIX} values, passes others through.
     *  A value that can't be decrypted (key gone, e.g. after a device restore) reads as "". */
    static String decrypt(String stored) {
        if (!isEncrypted(stored)) return stored == null ? "" : stored;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return "";
        try {
            byte[] in = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
            if (in.length <= IV_LEN) return "";
            Cipher c = Cipher.getInstance(TRANSFORM);
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, in, 0, IV_LEN));
            byte[] pt = c.doFinal(in, IV_LEN, in.length - IV_LEN);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "stored secret unreadable (" + e.getClass().getSimpleName()
                    + "); re-enter it in Settings");
            return "";
        }
    }

    @TargetApi(Build.VERSION_CODES.M)   // callers check SDK_INT first
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        KeyStore.Entry e = ks.getEntry(ALIAS, null);
        if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }
}
