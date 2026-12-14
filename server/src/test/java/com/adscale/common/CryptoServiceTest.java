package com.adscale.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CryptoServiceTest {

    private final CryptoService crypto = new CryptoService("", "dev-only-secret-at-least-32-bytes-long");

    @Test
    void encryptsAndDecryptsIdCard() {
        String cipher = crypto.encrypt("110101199003071234");
        assertTrue(crypto.isEncrypted(cipher));
        assertFalse(cipher.contains("110101199003071234"));
        assertEquals("110101199003071234", crypto.decryptIfNeeded(cipher));
    }

    @Test
    void samePlaintextUsesDifferentIv() {
        assertNotEquals(crypto.encrypt("110101199003071234"), crypto.encrypt("110101199003071234"));
    }

    @Test
    void plainValuePassesThrough() {
        assertEquals("110101199003071234", crypto.decryptIfNeeded("110101199003071234"));
        assertFalse(crypto.isEncrypted(null));
    }
}
