/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.app.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Password encryption utility for .holzyn project packages.
 *
 * Encrypts sensitive configuration blocks such as settings/apis.json. A key is derived from
 * the user password with PBKDF2 (HMAC-SHA256, at least 210000 iterations) and used with
 * AES-256-GCM; the ciphertext format is v1:<saltBase64>:<ivBase64>:<dataBase64>, and a fresh
 * salt and IV are generated for every call.
 *
 * This differs from API key encryption (AesCipherService): here the key is derived from a
 * user passphrase so that it can travel with an exported package, while the decryption key
 * lives in memory only and is never written to disk.
 */
@Slf4j
@Component
public class HolzynCrypto {

    /** Ciphertext version prefix. */
    private static final String PREFIX = "v1:";

    /** Key derivation algorithm: PBKDF2 with HMAC-SHA256. */
    private static final String PBKDF2_ALGO = "PBKDF2WithHmacSHA256";

    /** Encryption algorithm: AES-GCM without padding. */
    private static final String CIPHER_ALGO = "AES/GCM/NoPadding";

    /** Key algorithm name. */
    private static final String KEY_ALGO = "AES";

    /** GCM authentication tag length in bits (128). */
    private static final int TAG_BITS = 128;

    /** IV length in bytes (12, the value recommended for GCM). */
    private static final int IV_BYTES = 12;

    /** PBKDF2 salt length in bytes (16). */
    private static final int SALT_BYTES = 16;

    /** PBKDF2 iteration count. */
    private static final int ITERATIONS = 210_000;

    /** Derived key length in bits (256). */
    private static final int KEY_BITS = 256;

    /** Random number source. */
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Encrypts the plaintext with the password, generating a random salt and IV for every
     * call.
     *
     * The plaintext is typically the JSON text of apis.json. Returns the ciphertext in the
     * form v1:salt:iv:data with every part base64 encoded, or null when the plaintext is
     * empty or the password is missing.
     */
    public String encrypt(String plain, String password) {
        if (plain == null || plain.isBlank() || password == null || password.isEmpty()) {
            return null;
        }
        try {
            byte[] salt = new byte[SALT_BYTES];
            secureRandom.nextBytes(salt);
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            SecretKeySpec key = deriveKey(password, salt);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] enc = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(salt) + ":"
                    + Base64.getEncoder().encodeToString(iv) + ":"
                    + Base64.getEncoder().encodeToString(enc);
        } catch (Exception e) {
            log.error("密码加密失败", e);
            throw new IllegalStateException("密码加密失败", e);
        }
    }

    /**
     * Decrypts ciphertext with the password.
     *
     * Accepts the form v1:salt:iv:data and returns null for a wrong password, an invalid
     * format, or any decryption failure.
     */
    public String decrypt(String cipherText, String password) {
        if (cipherText == null || cipherText.isBlank() || password == null || password.isEmpty()) {
            return null;
        }
        try {
            String payload = cipherText.startsWith(PREFIX) ? cipherText.substring(PREFIX.length()) : cipherText;
            String[] parts = payload.split(":", 3);
            if (parts.length != 3) {
                return null;
            }
            byte[] salt = Base64.getDecoder().decode(parts[0]);
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] enc = Base64.getDecoder().decode(parts[2]);
            SecretKeySpec key = deriveKey(password, salt);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGO);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(enc), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // Wrong password or corrupted data: return null and let the caller clear the value
            // and report it.
            return null;
        }
    }

    /**
     * Derives a 256-bit AES key with PBKDF2. A derivation failure propagates to the caller,
     * which reports it as an encryption failure.
     */
    private SecretKeySpec deriveKey(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS);
        SecretKeyFactory factory = SecretKeyFactory.getInstance(PBKDF2_ALGO);
        byte[] keyBytes = factory.generateSecret(spec).getEncoded();
        return new SecretKeySpec(keyBytes, KEY_ALGO);
    }
}
