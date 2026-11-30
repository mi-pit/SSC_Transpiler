package cz.mipit.sscc.ssc.compiler.visitors;

import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.util.annotations.NotNull;
import cz.mipit.sscc.util.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

public class TypedExpression {
    private final String expression;
    private final @Nullable SuperstructVariable superstructVariable;

    private TypedExpression(String expression, SuperstructVariable superstructVariable) {
        this.expression = Objects.requireNonNull(expression);
        this.superstructVariable = superstructVariable;
    }

    public static TypedExpression empty() {
        return nonSuperstruct("");
    }

    public static TypedExpression nonSuperstruct(String expression) {
        return maybeSuperstruct(expression, Optional.empty());
    }

    public static TypedExpression maybeSuperstruct(
            String expression,
            Optional<SuperstructVariable> superstructVariable
    ) {
        return _superstruct(expression, superstructVariable.orElse(null));
    }

    public static TypedExpression superstruct(
            final String expression,
            final @NotNull SuperstructVariable superstructVariable
    ) {
        return _superstruct(expression, Objects.requireNonNull(superstructVariable));
    }

    private static TypedExpression _superstruct(
            final String expression,
            final @Nullable SuperstructVariable superstructVariable
    ) {
        return new TypedExpression(expression, superstructVariable);
    }

    public String expression() {
        return expression;
    }

    public Optional<SuperstructVariable> superstructVariable() {
        return Optional.ofNullable(superstructVariable);
    }

    public boolean typeEquals(TypedExpression that) {
        Objects.requireNonNull(that);

        if (superstructVariable == null) {
            return that.superstructVariable == null;
        }
        if (that.superstructVariable == null) {
            return false;
        }

        final boolean ssEq = Objects.equals(
                superstructVariable.getSuperstruct(),
                that.superstructVariable.getSuperstruct()
        );
        final boolean pointersEq = superstructVariable.getPointers().size() == that.superstructVariable.getPointers().size();
        return ssEq && pointersEq;
    }

    @Override
    public String toString() {
        return expression() + " (" + superstructVariable + ")";
    }
}
