package cz.mipit.sscc.ssc.compiler.data.ss;

import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.util.annotations.Nullable;
import org.antlr.v4.runtime.ParserRuleContext;

import java.util.Optional;

public class Field {
    private final boolean isPrivate;
    private final String declaration;
    private final String identifier;

    private final @Nullable SuperstructType superstructType;
    private final ParserRuleContext ctx;

    public Field(
            final boolean isPrivate,
            final String declarationSpecifiers,
            final String declarator,
            final String identifier,
            final @Nullable SuperstructType superstructType,
            final ParserRuleContext ctx
    ) {
        this.isPrivate = isPrivate;

        this.declaration = declarationSpecifiers + " " + declarator;
        this.identifier = identifier;

        this.superstructType = superstructType;
        this.ctx = ctx;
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

    public ParserRuleContext getContext() {
        return ctx;
    }

    public Optional<SuperstructType> getSuperstructVariable() {
        return Optional.ofNullable(superstructType);
    }

    @Override
    public String toString() {
        return "Field{" + getWhole() + "}";
    }
}
