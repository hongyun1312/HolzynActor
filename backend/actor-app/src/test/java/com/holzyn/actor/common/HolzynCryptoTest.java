package com.holzyn.actor.app.common;

import com.holzyn.actor.app.common.HolzynCrypto;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit test of the password based encryption helper used for sensitive data in world packages.
 * It covers the PBKDF2 and AES-GCM round trip, a null result for a wrong password, the randomness of the salt
 * and initialisation vector, and the guard on empty input.
 */
class HolzynCryptoTest {

    /** Round trip: the correct password restores the plaintext. */
    @Test
    void encryptDecryptRoundTrip() {
        HolzynCrypto crypto = new HolzynCrypto();
        String plain = "{\"apis\":[{\"name\":\"DeepSeek\",\"apiKeyCipher\":\"v1:xxx\"}]}";
        String cipher = crypto.encrypt(plain, "mypassword123");
        assertEquals(plain, crypto.decrypt(cipher, "mypassword123"));
    }

    /** A wrong password yields null on decryption, which clears the sensitive configuration and reports it. */
    @Test
    void decryptWithWrongPasswordReturnsNull() {
        HolzynCrypto crypto = new HolzynCrypto();
        String cipher = crypto.encrypt("secret-config", "correct-password");
        assertNull(crypto.decrypt(cipher, "wrong-password"));
    }

    /** Randomness: encrypting the same plaintext twice yields different results, because the salt and the initialisation vector are fresh each time. */
    @Test
    void encryptIsRandomized() {
        HolzynCrypto crypto = new HolzynCrypto();
        String c1 = crypto.encrypt("same-plain", "pw");
        String c2 = crypto.encrypt("same-plain", "pw");
        assertNotEquals(c1, c2);
    }

    /** Guard on empty input: an empty plaintext or password is not encrypted and yields null. */
    @Test
    void emptyInputsReturnNull() {
        HolzynCrypto crypto = new HolzynCrypto();
        assertNull(crypto.encrypt("", "pw"));
        assertNull(crypto.encrypt("plain", ""));
        assertNull(crypto.decrypt(null, "pw"));
        assertNull(crypto.decrypt("cipher", ""));
    }
}
