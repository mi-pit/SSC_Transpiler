package cz.mipit.sscc.args;

import cz.mipit.sscc.util.annotations.Nullable;

import java.util.List;
import java.util.Objects;

import static cz.mipit.sscc.util.SSCCUtil.Text.INDENT;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;

final class Option<T> {
    private final OptionString strings;
    private final String name, description;
    private final List<String> argumentDescription;

    private final Class<T> type;
    private final T defaultValue;
    private T value;

    private final NextOperation nextOperation;

    private final boolean isUnstable;

    public Option(
            final OptionString optstr,
            final String name,
            final String description,
            final List<String> arguments,
            final Class<T> type,
            final @Nullable T defaultValue,
            final NextOperation nextOperation,
            final boolean isUnstable
    ) {
        this.strings = Objects.requireNonNull(optstr, "option string");
        this.name = Objects.requireNonNull(name, "name");
        this.description = Objects.requireNonNull(description, "description");
        this.argumentDescription = Objects.requireNonNull(arguments, "arguments");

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
                    .append(Colors.GRAY)
                    .append("(unstable)")
                    .append(COLOR_DEFAULT);
        }
        sBuilder.append(System.lineSeparator())

                .append(INDENT)
                .append( strings.formatted( argumentDescription.size() ) )
                .append(System.lineSeparator())

                .append(INDENT)
                .append(INDENT)
                .append("> ")
                .append(description)
                .append(System.lineSeparator());

        if (!argumentDescription.isEmpty()) {
            sBuilder
                    .append(INDENT)
                    .append(INDENT)
                    .append("> ")
                    //.append(Colors.ARGUMENT)
                    .append("argument")
                    //.append(COLOR_DEFAULT)
                    .append(" description: ")
                    .append(String.join(", ", argumentDescription))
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

    public NextOperation nextOperation() {
        return nextOperation;
    }
}
