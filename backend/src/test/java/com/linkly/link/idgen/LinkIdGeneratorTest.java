package com.linkly.link.idgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LinkIdGeneratorTest {

    private static final BigInteger MULTIPLIER = new BigInteger("12345678901234567");
    private static final String NEXT_ID_SQL = "SELECT nextval('link_id_seq')";

    @Test
    void nextCombinesTheDatabaseSequenceAndScrambledCode() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForObject(NEXT_ID_SQL, Long.class)).thenReturn(42L);
        LinkIdGenerator generator = new LinkIdGenerator(jdbcTemplate, MULTIPLIER.toString());

        GeneratedLinkId generated = generator.next();

        assertEquals(42L, generated.id());
        assertEquals(LinkIdGenerator.codeFor(42L, MULTIPLIER), generated.code());
        verify(jdbcTemplate).queryForObject(NEXT_ID_SQL, Long.class);
    }

    @Test
    void rejectsMissingOrMalformedScrambleKey() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        assertThrows(IllegalStateException.class, () -> new LinkIdGenerator(jdbcTemplate, "").next());
        assertThrows(IllegalStateException.class, () -> new LinkIdGenerator(jdbcTemplate, null).next());
    }

    @Test
    void rejectsInvalidScrambleKeyBeforeReadingSequence() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        LinkIdGenerator generator = new LinkIdGenerator(jdbcTemplate, "2");

        assertThrows(IllegalStateException.class, generator::next);
    }

    @Test
    void rejectsNullDatabaseSequenceResult() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForObject(NEXT_ID_SQL, Long.class)).thenReturn(null);

        assertThrows(IllegalStateException.class, () -> new LinkIdGenerator(jdbcTemplate, "12345").nextId());
    }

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
