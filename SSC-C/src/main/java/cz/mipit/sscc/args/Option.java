package cz.mipit.sscc.args;

import cz.mipit.sscc.util.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static cz.mipit.sscc.util.SSCCUtil.Text.INDENT;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;

public final class Option<T> {
    private final OptionString strings;
    private final String name;
    private final String description;
    private final List<Argument> arguments;

    private final Class<T> type;
    private final T defaultValue;
    private T value;

    private final NextOperation nextOperation;

    private final boolean isUnstable;

    record Argument(String shortName, String description) {
        String formattedShortName() {
            return Colors.ARGUMENT + "‹" + shortName + "›" + COLOR_DEFAULT;
        }
    }

    Option(
            final OptionString optstr,
            final String name,
            final String description,
            final List<Argument> arguments,
            final Class<T> type,
            final @Nullable T defaultValue,
            final NextOperation nextOperation,
            final boolean isUnstable
    ) {
        this.strings = Objects.requireNonNull(optstr, "option string");
        this.name = Objects.requireNonNull(name, "name");
        this.description = Objects.requireNonNull(description, "description");
        this.arguments = Objects.requireNonNull(arguments, "arguments");

        this.type = Objects.requireNonNull(type, "type class");
        this.defaultValue = value = defaultValue;

        this.nextOperation = nextOperation;

        this.isUnstable = isUnstable;
    }


    public String formatted() {
        final StringBuilder sBuilder = new StringBuilder()
                .append(INDENT)
                .append(Colors.NAME)
                .append(name)
                .append(COLOR_DEFAULT);

        if (isUnstable) {
            sBuilder
                    .append(" ")
                    .append(Colors.FORE_GRAY)
                    .append("(unstable)")
                    .append(COLOR_DEFAULT);
        }
        sBuilder.append(System.lineSeparator())

                .append(INDENT)
                .append(strings.formatted(arguments))
                .append(System.lineSeparator())

                .append(INDENT)
                .append(INDENT)
                .append("> ")
                .append(description)
                .append(System.lineSeparator());

        if (!arguments.isEmpty()) {
            sBuilder
                    .append(INDENT)
                    .append(INDENT)
                    .append("> ")
                    //.append(Colors.ARGUMENT)
                    .append("argument")
                    //.append(COLOR_DEFAULT)
                    .append(" description: ")
                    .append(
                            arguments.stream()
                                    .map(Argument::description)
                                    .collect(Collectors.joining(", "))
                    )
                    .append(System.lineSeparator());
        }

        return sBuilder.toString();
    }

    public void print() {
        System.out.println(formatted());
    }

    public T value() {
        return value;
    }

    public void setValue(Object value) {
        if (!type.isInstance(value)) {
            throw new IllegalArgumentException(
                    "Cannot assign value of type '%s' to a field of type '%s'".formatted(value.getClass(), type)
            );
        }
        this.value = type.cast(value);
    }

    public T defaultValue() {
        return defaultValue;
    }

    public boolean matches(String value) {
        return strings.matches(value);
    }

    NextOperation nextOperation() {
        return nextOperation;
    }
}
