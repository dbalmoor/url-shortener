package com.linkly.link.idgen;

import java.math.BigInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class LinkIdGenerator {

    private static final BigInteger THIRTY_ONE = BigInteger.valueOf(31);

    private final JdbcTemplate jdbcTemplate;
    private final String configuredScrambleKey;

    public LinkIdGenerator(
            JdbcTemplate jdbcTemplate,
            @Value("${linkly.id.scramble-key:}") String configuredScrambleKey) {
        this.jdbcTemplate = jdbcTemplate;
        this.configuredScrambleKey = configuredScrambleKey;
    }

    public GeneratedLinkId next() {
        BigInteger multiplier = parseAndValidateMultiplier(configuredScrambleKey);
        long sequenceValue = nextId();
        return new GeneratedLinkId(sequenceValue, codeFor(sequenceValue, multiplier));
    }

    public long nextId() {
        Long sequenceValue = jdbcTemplate.queryForObject("SELECT nextval('link_id_seq')", Long.class);
        if (sequenceValue == null) {
            throw new IllegalStateException("PostgreSQL did not return a link ID");
        }
        return sequenceValue;
    }

    static String codeFor(long sequenceValue, BigInteger multiplier) {
        if (sequenceValue <= 0 || BigInteger.valueOf(sequenceValue).compareTo(Base62Encoder.CODE_SPACE) >= 0) {
            throw new IllegalArgumentException("Sequence value must be in the range [1, 62^7)");
        }
        validateMultiplier(multiplier);
        BigInteger scrambled = BigInteger.valueOf(sequenceValue)
                .multiply(multiplier)
                .mod(Base62Encoder.CODE_SPACE);
        return Base62Encoder.encode(scrambled);
    }

    private static BigInteger parseAndValidateMultiplier(String configuredValue) {
        try {
            BigInteger multiplier = new BigInteger(configuredValue);
            validateMultiplier(multiplier);
            return multiplier;
        } catch (NumberFormatException | NullPointerException exception) {
            throw new IllegalStateException("ID_SCRAMBLE_KEY must be a configured positive integer", exception);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "ID_SCRAMBLE_KEY must be positive, odd, and not divisible by 31", exception);
        }
    }

    private static void validateMultiplier(BigInteger multiplier) {
        if (multiplier.signum() <= 0
                || !multiplier.testBit(0)
                || multiplier.mod(THIRTY_ONE).signum() == 0) {
            throw new IllegalArgumentException("Multiplier must be positive, odd, and not divisible by 31");
        }
    }
}
