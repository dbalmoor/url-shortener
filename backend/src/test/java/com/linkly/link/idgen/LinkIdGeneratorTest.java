package com.linkly.link.idgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LinkIdGeneratorTest {

    private static final BigInteger MULTIPLIER = new BigInteger("12345678901234567");

    @Test
    void scrambledMappingIsBijectiveForASampleRange() {
        Set<String> codes = new HashSet<>();

        for (long sequenceValue = 1; sequenceValue <= 10_000; sequenceValue++) {
            String code = LinkIdGenerator.codeFor(sequenceValue, MULTIPLIER);
            assertEquals(Base62Encoder.CODE_LENGTH, code.length());
            assertTrue(codes.add(code), "Duplicate code for sequence " + sequenceValue);
        }

        assertEquals(10_000, codes.size());
    }

    @Test
    void rejectsMultiplierThatIsNotCoprimeToTheCodeSpace() {
        assertThrows(IllegalArgumentException.class, () -> LinkIdGenerator.codeFor(1, BigInteger.valueOf(2)));
        assertThrows(IllegalArgumentException.class, () -> LinkIdGenerator.codeFor(1, BigInteger.valueOf(31)));
        assertThrows(IllegalArgumentException.class, () -> LinkIdGenerator.codeFor(1, BigInteger.ZERO));
    }

    @Test
    void rejectsSequenceValuesOutsideTheCodeSpace() {
        assertThrows(IllegalArgumentException.class, () -> LinkIdGenerator.codeFor(0, MULTIPLIER));
        assertThrows(
                IllegalArgumentException.class,
                () -> LinkIdGenerator.codeFor(Base62Encoder.CODE_SPACE.longValueExact(), MULTIPLIER));
    }

    @Test
    void differentSequenceValuesProduceDifferentCodes() {
        assertNotEquals(
                LinkIdGenerator.codeFor(1, MULTIPLIER),
                LinkIdGenerator.codeFor(2, MULTIPLIER));
    }
}
