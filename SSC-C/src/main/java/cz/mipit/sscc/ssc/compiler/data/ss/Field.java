package cz.mipit.sscc.ssc.compiler.data.ss;

import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.util.annotations.Nullable;

import java.util.Optional;

public class Field {
    private final boolean isPrivate;
    private final String declaration;
    private final String identifier;

    private final @Nullable SuperstructVariable superstructVariable;

    public Field(
            final boolean isPrivate,
            final String declarationSpecifiers,
            final String declarator,
            final String identifier,
            final @Nullable SuperstructVariable superstructVariable
    ) {
        this.isPrivate = isPrivate;

        this.declaration = declarationSpecifiers + " " + declarator;

        this.identifier = identifier;

        this.superstructVariable = superstructVariable;
    }

    public String getWhole() {
        return declaration;
    }

    public String getName() {
        return identifier;
    }

    public boolean isPrivate() {
        return isPrivate;
    }

    public Optional<SuperstructVariable> getSuperstructVariable() {
        return Optional.ofNullable(superstructVariable);
    }

    @Override
    public String toString() {
        return "Field{" + getWhole() + "}";
    }
}
