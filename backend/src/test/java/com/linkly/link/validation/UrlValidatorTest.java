package com.linkly.link.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.linkly.link.exception.LinkException;
import org.junit.jupiter.api.Test;

class UrlValidatorTest {

    private final UrlValidator validator = new UrlValidator("localhost");

    @Test
    void acceptsHttpAndHttpsUrlsWithPublicIpAddresses() {
        assertDoesNotThrow(() -> validator.validate("http://8.8.8.8/path"));
        assertDoesNotThrow(() -> validator.validate("https://[2606:4700:4700::1111]/"));
    }

    @Test
    void rejectsUnsupportedOrMalformedUrls() {
        assertThrows(LinkException.class, () -> validator.validate("ftp://8.8.8.8/file"));
        assertThrows(LinkException.class, () -> validator.validate("https:///missing-host"));
        assertThrows(LinkException.class, () -> validator.validate("https://user:pass@8.8.8.8/"));
        assertThrows(LinkException.class, () -> validator.validate("https://8.8.8.8/" + "a".repeat(2048)));
    }

    @Test
    void rejectsLinklyLocalhostAndSubdomains() {
        assertThrows(LinkException.class, () -> validator.validate("http://localhost:8080/api"));
        assertThrows(LinkException.class, () -> validator.validate("https://admin.localhost/"));
    }

    @Test
    void rejectsPrivateLoopbackLinkLocalAndUniqueLocalAddresses() {
        assertThrows(LinkException.class, () -> validator.validate("http://10.1.2.3/"));
        assertThrows(LinkException.class, () -> validator.validate("http://172.16.0.1/"));
        assertThrows(LinkException.class, () -> validator.validate("http://192.168.1.2/"));
        assertThrows(LinkException.class, () -> validator.validate("http://127.0.0.1/"));
        assertThrows(LinkException.class, () -> validator.validate("http://169.254.1.1/"));
        assertThrows(LinkException.class, () -> validator.validate("http://[fd00::1]/"));
    }
}
