package cz.mipit.sscc.args;

import java.util.List;
import java.util.Objects;
import java.util.SequencedSet;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;

class OptionString {
    private final SequencedSet<String> values;

    public OptionString(final String... values) {
        if (Objects.requireNonNull(values).length == 0) {
            throw new IllegalArgumentException("Must provide at least one value");
        }

        // throw if an element is null
        this.values = new TreeSet<>(List.of(values)).reversed();
    }

    public String formatted(final List<Option.Argument> args) {
        final String argString = args.stream()
                .map(Option.Argument::formattedShortName)
                .map(" "::concat)
                .collect(Collectors.joining(""));

        final StringJoiner joiner = new StringJoiner(", ");
        for (String value : values) {
            value = Colors.OPTION + value + COLOR_DEFAULT;
            joiner.add(value + argString);
        }

        return joiner.toString();
    }

    public boolean matches(String value) {
        return values.contains(value);
    }
}
