package com.linkly.link.validation;

import com.linkly.link.exception.LinkException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class UrlValidator {

    private final String ownHost;

    public UrlValidator(@Value("${linkly.link.own-host:localhost}") String ownHost) {
        this.ownHost = normalizeHost(ownHost);
    }

    public void validate(String value) {
        if (value == null || value.isBlank() || value.length() > 2048) {
            throw invalidUrl();
        }

        URI uri;
        try {
            uri = new URI(value);
        } catch (IllegalArgumentException | java.net.URISyntaxException exception) {
            throw invalidUrl();
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (!uri.isAbsolute()
                || scheme == null
                || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                || host == null
                || host.isBlank()
                || uri.getRawUserInfo() != null
                || host.contains("%")) {
            throw invalidUrl();
        }

        String normalizedHost = normalizeHost(host);
        if (isOwnHost(normalizedHost) || isLocalhostName(normalizedHost)) {
            throw invalidUrl();
        }

        try {
            for (InetAddress address : InetAddress.getAllByName(normalizedHost)) {
                if (isNonPublicAddress(address)) {
                    throw invalidUrl();
                }
            }
        } catch (UnknownHostException exception) {
            throw invalidUrl();
        }
    }

    private boolean isOwnHost(String host) {
        return host.equals(ownHost) || host.endsWith("." + ownHost);
    }

    private static String normalizeHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        return normalized;
    }

    private static boolean isLocalhostName(String host) {
        return host.equals("localhost") || host.endsWith(".localhost");
    }

    private static boolean isNonPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            return first == 0
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 198 && (second == 18 || second == 19));
        }
        return (Byte.toUnsignedInt(bytes[0]) & 0xFE) == 0xFC;
    }

    private static LinkException invalidUrl() {
        return new LinkException(
                HttpStatus.BAD_REQUEST,
                "URL must be a valid public HTTP or HTTPS URL and cannot target Linkly");
    }
}
