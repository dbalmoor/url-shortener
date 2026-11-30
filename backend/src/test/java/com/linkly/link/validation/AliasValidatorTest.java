package com.linkly.link.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.linkly.link.exception.LinkException;
import org.junit.jupiter.api.Test;

class AliasValidatorTest {

    private final AliasValidator validator = new AliasValidator();

    @Test
    void acceptsAliasesWithinTheAllowedFormat() {
        assertEquals("my-link_1", validator.validate("my-link_1"));
    }

    @Test
    void rejectsAliasesOutsideLengthOrCharacterRules() {
        assertThrows(LinkException.class, () -> validator.validate("ab"));
        assertThrows(LinkException.class, () -> validator.validate("invalid.alias"));
        assertThrows(LinkException.class, () -> validator.validate("a".repeat(31)));
    }

    @Test
    void rejectsReservedAliasesCaseInsensitively() {
        assertThrows(LinkException.class, () -> validator.validate("API"));
        assertThrows(LinkException.class, () -> validator.validate("swagger-ui"));
    }
}
