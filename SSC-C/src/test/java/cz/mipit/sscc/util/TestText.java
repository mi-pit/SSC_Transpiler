package cz.mipit.sscc.util;

import cz.mipit.sscc.ssc.compiler.visitors.convertors.TemplateDispatchConvertor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.Random;

public class TestText {
    static final int N_LETTERS = 'Z' - 'A' + 1;
    static final Random random = new Random();
    static final String[] randomStrings = new String[10];

    @BeforeEach
    void setUp() {
        for (int i = 0; i < randomStrings.length; i++) {
            final StringBuilder randStr = random
                    .ints(Math.abs(random.nextInt()) % 1024)
                    .map(_i -> {
                        _i %= N_LETTERS;
                        _i += 'A';
                        if (random.nextBoolean()) {
                            _i = Character.toLowerCase(_i);
                        }
                        return _i;
                    })
                    .collect(
                            () -> new StringBuilder("A"),
                            (sb, num) -> sb.append((char) num),
                            (s1, s2) -> {}
                    );
            randomStrings[i] = randStr.toString();
        }
    }

    @SuppressWarnings("OptionalGetWithoutIsPresent")
    @Test
    void testIdentifierVerification() {
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("num").isEmpty());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("i").isEmpty());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("_starts_with_underscore").isEmpty());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier(
                "really_long_identifier_with_some_underscores_as_well_but_no_spaces").isEmpty());

        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier(
                "really_long_identifier_with_some_underscores_as_well with_a_space").isPresent());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("1starts_with_number").isPresent());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("").isPresent());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("1").isPresent());
        Assertions.assertTrue(SSCCUtil.Text.verifyStringCanBeIdentifier("char*").isPresent());

        Assertions.assertTrue(
                SSCCUtil.Text.verifyStringCanBeIdentifier(
                        TemplateDispatchConvertor.convertTypeToIdentifierPart("char *")
                ).isEmpty()
        );

        for (final String randomString : randomStrings) {
            final String converted = TemplateDispatchConvertor.convertTypeToIdentifierPart(randomString);
            System.out.println("Original String:  " + randomString);
            System.out.println("Converted String: " + converted);

            final OptionalInt optInt = SSCCUtil.Text.verifyStringCanBeIdentifier(converted);
            Assertions.assertTrue(
                    optInt.isEmpty(),
                    () -> "String='" + converted + "'; the offending char='" + converted.charAt(optInt.getAsInt()) + "'"
            );
        }
    }
}
