package com.linkly.link.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.linkly.link.exception.LinkException;
import java.util.List;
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
        assertThrows(LinkException.class, () -> validator.validate("//8.8.8.8/path"));
        assertThrows(LinkException.class, () -> validator.validate("https://[invalid"));
        assertThrows(LinkException.class, () -> validator.validate("https://linkly-unresolvable.invalid/"));
        assertThrows(LinkException.class, () -> validator.validate("https://user:pass@8.8.8.8/"));
        assertThrows(LinkException.class, () -> validator.validate("https://8.8.8.8/" + "a".repeat(2048)));
        assertThrows(LinkException.class, () -> validator.validate(null));
        assertThrows(LinkException.class, () -> validator.validate("   "));
    }

    @Test
    void rejectsLinklyLocalhostAndSubdomains() {
        assertThrows(LinkException.class, () -> validator.validate("http://localhost:8080/api"));
        assertThrows(LinkException.class, () -> validator.validate("https://admin.localhost/"));
        assertThrows(LinkException.class, () -> new UrlValidator("linkly.example.com").validate("https://linkly.example.com/"));
        assertThrows(
                LinkException.class,
                () -> new UrlValidator("LINKLY.EXAMPLE.COM..").validate("https://api.linkly.example.com/"));
        assertThrows(
                LinkException.class,
                () -> new UrlValidator("external.example.com").validate("https://localhost/"));
        assertThrows(
                LinkException.class,
                () -> new UrlValidator("[2606:4700:4700::1111]")
                        .validate("https://[2606:4700:4700::1111]/"));
        assertThrows(LinkException.class, () -> validator.validate("https://[fe80::1%25eth0]/"));
    }

    @Test
    void rejectsPrivateLoopbackLinkLocalAndUniqueLocalAddresses() {
        List.of(
                        "http://0.1.2.3/",
                        "http://10.1.2.3/",
                        "http://100.64.0.1/",
                        "http://172.16.0.1/",
                        "http://192.168.1.2/",
                        "http://198.18.0.1/",
                        "http://127.0.0.1/",
                        "http://169.254.1.1/",
                        "http://224.0.0.1/",
                        "http://[fd00::1]/")
                .forEach(url -> assertThrows(LinkException.class, () -> validator.validate(url)));
    }
}
