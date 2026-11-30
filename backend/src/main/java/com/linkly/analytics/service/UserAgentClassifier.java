package com.linkly.analytics.service;

import com.linkly.analytics.entity.BrowserDevice;
import java.io.IOException;
import java.util.Locale;
import org.springframework.stereotype.Component;
import ua_parser.Client;
import ua_parser.Parser;

@Component
public class UserAgentClassifier {

    private final Parser parser;

    public UserAgentClassifier() throws IOException {
        this.parser = new Parser();
    }

    public BrowserDevice classify(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return new BrowserDevice("Unknown", "desktop");
        }
        Client client = parser.parse(userAgent);
        String browser = client.userAgent.family;
        if (browser == null || browser.isBlank()) {
            browser = "Unknown";
        }

        String family = client.device.family;
        String device = classifyDevice(family);
        return new BrowserDevice(limit(browser, 40), device);
    }

    private static String classifyDevice(String family) {
        if (family == null || "Other".equalsIgnoreCase(family)) {
            return "desktop";
        }
        String normalizedFamily = family.toLowerCase(Locale.ROOT);
        if (normalizedFamily.contains("ipad")
                || normalizedFamily.contains("tablet")
                || normalizedFamily.contains("kindle")) {
            return "tablet";
        }
        return "mobile";
    }

    private static String limit(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
