package com.linkly.link.idgen;

import java.math.BigInteger;

public final class Base62Encoder {

    public static final int CODE_LENGTH = 7;
    public static final BigInteger RADIX = BigInteger.valueOf(62);
    public static final BigInteger CODE_SPACE = RADIX.pow(CODE_LENGTH);
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private Base62Encoder() {
    }

    public static String encode(BigInteger value) {
        if (value.signum() < 0 || value.compareTo(CODE_SPACE) >= 0) {
            throw new IllegalArgumentException("Value must be in the range [0, 62^7)");
        }

        char[] code = new char[CODE_LENGTH];
        BigInteger remaining = value;
        for (int position = CODE_LENGTH - 1; position >= 0; position--) {
            BigInteger[] quotientAndRemainder = remaining.divideAndRemainder(RADIX);
            code[position] = ALPHABET.charAt(quotientAndRemainder[1].intValueExact());
            remaining = quotientAndRemainder[0];
        }
        return new String(code);
    }
}
