package com.linkly.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.linkly.analytics.entity.BrowserDevice;
import org.junit.jupiter.api.Test;

class UserAgentClassifierTest {

    @Test
    void classifiesBrowserAndDesktopFromUserAgent() throws Exception {
        UserAgentClassifier classifier = new UserAgentClassifier();

        BrowserDevice result = classifier.classify(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/120.0.0.0 Safari/537.36");

        assertTrue(result.browser().contains("Chrome"));
        assertEquals("desktop", result.device());
    }

    @Test
    void classifiesMissingUserAgentAsUnknown() throws Exception {
        BrowserDevice result = new UserAgentClassifier().classify(null);

        assertEquals("Unknown", result.browser());
        assertEquals("desktop", result.device());
    }
}
