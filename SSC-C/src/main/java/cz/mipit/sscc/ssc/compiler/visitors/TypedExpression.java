package cz.mipit.sscc.ssc.compiler.visitors;

import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.util.annotations.NotNull;
import cz.mipit.sscc.util.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

public class TypedExpression {
    private final String expression;
    private final @Nullable SuperstructType superstructType;
    private final boolean arrayLen;

    private TypedExpression(
            final String expression,
            final SuperstructType superstructType,
            final boolean arrayLen
    ) {
        this.expression = Objects.requireNonNull(expression);
        this.superstructType = superstructType;
        this.arrayLen = arrayLen;
    }

    public static TypedExpression empty() {
        return nonSuperstruct("");
    }

    public static TypedExpression nonSuperstruct(String expression) {
        return maybeSuperstruct(expression, Optional.empty());
    }

    public static TypedExpression maybeSuperstruct(
            final String expression,
            final Optional<SuperstructType> superstructVariable
    ) {
        return new TypedExpression(expression, superstructVariable.orElse(null), false);
    }

    public static TypedExpression superstruct(
            final String expression,
            final @NotNull SuperstructType superstructType
    ) {
        return new TypedExpression(expression, Objects.requireNonNull(superstructType), false);
    }

    public static TypedExpression arrayLen(
            final String expression,
            final @NotNull SuperStruct arrayType
    ) {
        return new TypedExpression(
                expression,
                SuperstructType.type(
                        arrayType, Pointer.none()
                ),
                true
        );
    }


    public String expression() {
        return expression;
    }

    public Optional<SuperstructType> superstructVariable() {
        return Optional.ofNullable(superstructType);
    }

    public boolean isArrayLengthAccess() {
        return arrayLen;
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
