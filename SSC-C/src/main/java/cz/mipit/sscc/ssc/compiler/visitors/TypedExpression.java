package cz.mipit.sscc.ssc.compiler.visitors;

import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.util.annotations.NotNull;
import cz.mipit.sscc.util.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

public class TypedExpression {
    private final String expression;
    private final @Nullable SuperstructType superstructType;

    private TypedExpression(String expression, SuperstructType superstructType) {
        this.expression = Objects.requireNonNull(expression);
        this.superstructType = superstructType;
    }

    public static TypedExpression empty() {
        return nonSuperstruct("");
    }

    public static TypedExpression nonSuperstruct(String expression) {
        return maybeSuperstruct(expression, Optional.empty());
    }

    public static TypedExpression maybeSuperstruct(
            String expression,
            Optional<SuperstructType> superstructVariable
    ) {
        return _superstruct(expression, superstructVariable.orElse(null));
    }

    public static TypedExpression superstruct(
            final String expression,
            final @NotNull SuperstructType superstructType
    ) {
        return _superstruct(expression, Objects.requireNonNull(superstructType));
    }

    private static TypedExpression _superstruct(
            final String expression,
            final @Nullable SuperstructType superstructType
    ) {
        return new TypedExpression(expression, superstructType);
    }

    public String expression() {
        return expression;
    }

    public Optional<SuperstructType> superstructVariable() {
        return Optional.ofNullable(superstructType);
    }

    public boolean typeEquals(TypedExpression that) {
        Objects.requireNonNull(that);

        if (superstructType == null) {
            return that.superstructType == null;
        }
        if (that.superstructType == null) {
            return false;
        }

        final boolean ssEq = Objects.equals(
                superstructType.getSuperstruct(),
                that.superstructType.getSuperstruct()
        );
        final boolean pointersEq = superstructType.getPointers().size() == that.superstructType.getPointers().size();
        return ssEq && pointersEq;
    }

    @Override
    public String toString() {
        return expression() + " (" + superstructType + ")";
    }
}
