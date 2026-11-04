package com.linkly.link.idgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

class Base62EncoderTest {

    @Test
    void encodesZeroAndPadsToSevenCharacters() {
        assertEquals("0000000", Base62Encoder.encode(BigInteger.ZERO));
        assertEquals(7, Base62Encoder.encode(BigInteger.ONE).length());
    }

    @Test
    void encodesTheLargestValueInTheSevenCharacterSpace() {
        assertEquals(
                "zzzzzzz",
                Base62Encoder.encode(Base62Encoder.CODE_SPACE.subtract(BigInteger.ONE)));
    }

    @Test
    void rejectsValuesOutsideTheSevenCharacterSpace() {
        assertThrows(IllegalArgumentException.class, () -> Base62Encoder.encode(BigInteger.valueOf(-1)));
        assertThrows(
                IllegalArgumentException.class,
                () -> Base62Encoder.encode(Base62Encoder.CODE_SPACE));
    }
}
