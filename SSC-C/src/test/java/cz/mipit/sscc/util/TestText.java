package cz.mipit.sscc.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.Random;
import java.util.stream.Collectors;

public class TestText {
    static final int N_LETTERS = 'Z' - 'A' + 1;
    static final Random random = new Random();
    static final String[] randomStrings = new String[10];

    @BeforeEach
    void setUp() {
        for (int i = 0; i < randomStrings.length; i++) {
            final String randStr = random
                    .ints(Math.abs(random.nextInt()) % 1024)
                    .map(_i -> {
                        _i %= N_LETTERS;
                        _i += 'A';
                        if (random.nextBoolean()) {
                            _i = Character.toLowerCase(_i);
                        }
                        return _i;
                    })
                    .mapToObj(__i -> String.valueOf((char) __i))
                    .collect(
                            Collectors.joining("", "A", "")
                    );
            randomStrings[i] = randStr;
        }
    }

    @SuppressWarnings("OptionalGetWithoutIsPresent")
    @Test
    void testIdentifierVerification() {
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("num").isEmpty());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("i").isEmpty());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("_starts_with_underscore").isEmpty());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier(
                "really_long_identifier_with_some_underscores_as_well_but_no_spaces").isEmpty());

        Assertions.assertTrue(Util.verifyStringCanBeIdentifier(
                "really_long_identifier_with_some_underscores_as_well with_a_space").isPresent());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("1starts_with_number").isPresent());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("").isPresent());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("1").isPresent());
        Assertions.assertTrue(Util.verifyStringCanBeIdentifier("char*").isPresent());

        Assertions.assertTrue(
                Util.verifyStringCanBeIdentifier(
                        SSCCUtil.convertTypeToIdentifierPart("char *")
                ).isEmpty()
        );

        for (final String randomString : randomStrings) {
            final String converted = SSCCUtil.convertTypeToIdentifierPart(randomString);
            System.out.println("Original String:  " + randomString);
            System.out.println("Converted String: " + converted);

            final OptionalInt optInt = Util.verifyStringCanBeIdentifier(converted);
            Assertions.assertTrue(
                    optInt.isEmpty(),
                    () -> "String='" + converted + "'; the offending char='" + converted.charAt(optInt.getAsInt()) + "'"
            );
        }
    }

    @Test
    void testStringSimilarity() {
        Assertions.assertTrue(Util.isCloseEnough("_", "_"));
        Assertions.assertTrue(Util.isCloseEnough("Hello", "Helo"));
        Assertions.assertTrue(Util.isCloseEnough("Apend", "Append"));
        Assertions.assertTrue(Util.isCloseEnough("apend", "Append"));

        Assertions.assertFalse(Util.isCloseEnough("Hello", "World"));
        Assertions.assertFalse(Util.isCloseEnough("Hello", "_"));
        Assertions.assertFalse(Util.isCloseEnough("_", "Hello"));
        Assertions.assertFalse(Util.isCloseEnough("Foo", "bar"));

        Assertions.assertFalse(Util.isCloseEnough("foo", "Akafooka"));
        Assertions.assertFalse(Util.isCloseEnough("___function", "function"));
        Assertions.assertTrue(Util.isCloseEnough("_function", "function"));

        Assertions.assertTrue(Util.isCloseEnough("APPEND", "append"));
        Assertions.assertTrue(Util.isCloseEnough("_APPEND", "append"));
        Assertions.assertTrue(Util.isCloseEnough("ApeND_", "append"));

        Assertions.assertTrue(Util.isCloseEnough("estt", "test"));

        Assertions.assertTrue(Util.isCloseEnough(
                "this si a prety loong string with som ptyos",
                "this is a pretty long string with some typos"
        ));
    }


    private static final double SIMILARITY_THRESHOLD = 0.80;

    public static boolean isCloseEnough(String got, String tested) {
        if (got == null || tested == null) {
            return false;
        }
        if (got.equals(tested)) {
            return true;
        }

        String a = got.trim().toLowerCase();
        String b = tested.trim().toLowerCase();

        final int maxLen = Math.max(a.length(), b.length());
        if (maxLen == 0) {
            return true;
        }

        final int distance = levenshteinDistance(a, b);
        final double similarity = (double) (maxLen - distance) / maxLen;
        return similarity >= SIMILARITY_THRESHOLD;
    }

    private static int levenshteinDistance(String a, String b) {
        // Keep the shorter string in b to minimize memory usage: O(min(m, n))
        if (a.length() < b.length()) {
            String tmp = a;
            a = b;
            b = tmp;
        }

        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];

        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }

        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= b.length(); j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(
                        Math.min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                );
            }
            int[] swap = prev;
            prev = curr;
            curr = swap;
        }

        return prev[b.length()];
    }
}
