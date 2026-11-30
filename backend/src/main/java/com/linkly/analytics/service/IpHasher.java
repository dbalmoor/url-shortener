package com.linkly.analytics.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class IpHasher {

    private final byte[] salt;

    public IpHasher(@Value("${linkly.analytics.ip-hash-salt:}") String salt) {
        this.salt = salt.getBytes(StandardCharsets.UTF_8);
        if (this.salt.length < 32) {
            throw new IllegalArgumentException("IP_HASH_SALT must contain at least 32 bytes");
        }
    }

    public String hash(String address) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(address.getBytes(StandardCharsets.UTF_8));
            digest.update(salt);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
