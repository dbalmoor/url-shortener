package com.linkly.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class IpHasherTest {

    @Test
    void hashesAddressWithConfiguredSaltAndRequiresAtLeastThirtyTwoBytes() {
        IpHasher hasher = new IpHasher(randomSalt());
        String hash = hasher.hash("203.0.113.17");

        assertEquals(64, hash.length());
        assertNotEquals("203.0.113.17", hash);
        assertNotEquals(hash, new IpHasher(randomSalt()).hash("203.0.113.17"));
        assertThrows(IllegalArgumentException.class, () -> new IpHasher("short"));
    }

    private static String randomSalt() {
        byte[] salt = new byte[32];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }
}
