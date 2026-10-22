package cz.mipit.sscc.args;

import cz.mipit.sscc.util.color.ConsoleColorFactory;

import java.util.Arrays;
import java.util.Objects;
import java.util.SequencedSet;
import java.util.StringJoiner;
import java.util.TreeSet;

class OptionString {
    private final SequencedSet<String> values;

    public OptionString(final String... values) {
        if (Objects.requireNonNull(values).length == 0) {
            throw new IllegalArgumentException("Must provide at least one value");
        }

        // throw if an element is null
        this.values = new TreeSet<>(Arrays.asList(values));
    }

    public String formatted(final int nArgs) {
        final String argString = nArgs > 0
                ? (" " + Colors.ARGUMENT + "‹arg›" + ConsoleColorFactory.COLOR_DEFAULT).repeat(nArgs)
                : "";
        final StringJoiner joiner = new StringJoiner(", ");
        for (String value : values) {
            value = Colors.OPTION + value + ConsoleColorFactory.COLOR_DEFAULT;
            joiner.add(value + argString);
        }

        return joiner.toString();
    }

    public boolean matches(String value) {
        return values.contains(value);
    }
}
