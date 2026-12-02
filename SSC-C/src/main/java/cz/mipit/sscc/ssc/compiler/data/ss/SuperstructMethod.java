package cz.mipit.sscc.ssc.compiler.data.ss;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.annotations.Nullable;
import org.antlr.v4.runtime.ParserRuleContext;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class SuperstructMethod {
    private final FunctionSSCData metadata;

    private final String name;
    private final String header;
    private final @Nullable String definition;

    private final @Nullable SuperstructType returnType;

    private final ParserRuleContext context;


    protected SuperstructMethod(
            FunctionSSCData metadata,
            String name,
            String header,
            String definition,
            @Nullable SuperstructType returnType,
            ParserRuleContext context
    ) {
        Objects.requireNonNull(metadata);
        Objects.requireNonNull(name);
        Objects.requireNonNull(header);

        this.metadata = metadata;
        this.name = name;

        this.header = header;
        this.definition = definition;

        this.returnType = returnType;
        if (returnType != null) {
            Main.logger.printDebug(
                    () -> "Return type of '" + name + "' is 'object " + returnType.getSuperstruct().name() + "'"
            );
        }

        this.context = context;
    }

    public static SuperstructMethod header(
            FunctionSSCData metadata,
            String name,
            String header,
            VisitorDispatcher dispatcher,
            SSCParser.SimpleDeclarationContext headerCtx
    ) {
        return new SuperstructMethod(
                metadata,
                name,
                header,
                null,
                getSuperstructReturnType(
                        dispatcher,
                        headerCtx.declarationSpecifiers(),
                        Pointer.fromDeclarator(dispatcher, headerCtx.declarator())
                ).orElse(null),
                headerCtx
        );
    }

    public static SuperstructMethod definition(
            VisitorDispatcher dispatcher,
            FunctionSSCData metadata,
            String name,
            SSCParser.FunctionDefinitionContext context
    ) {
        final String definition = dispatcher.visit(context).expression();
        final String header = definition.split("\\{")[0];

        return new SuperstructMethod(
                metadata,
                name,
                header,
                definition,
                getSuperstructReturnType(
                        dispatcher,
                        context.simpleDeclaration().declarationSpecifiers(),
                        Pointer.fromDeclarator(dispatcher, context.simpleDeclaration().declarator())
                ).orElse(null),
                context
        );
    }

    public static Optional<SuperstructType> getSuperstructReturnType(
            final VisitorDispatcher dispatcher,
            final SSCParser.DeclarationSpecifiersContext declarationSpecifiers,
            final List<Pointer> pointers
    ) {
        assert declarationSpecifiers != null;
        final List<SSCParser.DeclarationSpecifierContext> declSpecs = declarationSpecifiers.declarationSpecifier();
        for (final SSCParser.DeclarationSpecifierContext declSpecCtx : declSpecs) {
            final SSCParser.TypeSpecifierContext typeSpecifier = declSpecCtx.typeSpecifier();
            if (typeSpecifier == null) {
                continue;
            }

            final Optional<String> maybeSSName = SSCCUtil.superstructNameFromTypeSpecifier(dispatcher, typeSpecifier);
            if (maybeSSName.isEmpty()) {
                continue;
            }
            final String ssName = maybeSSName.get();
            final Optional<SuperStruct> ss = dispatcher.state.getSuperstruct(ssName);
            if (ss.isPresent()) {
                final SuperstructType var = SuperstructType.variable(ss.get(), pointers, null);
                return Optional.of(var);
            }
        }
        return Optional.empty();
    }

    public String header() {
        return header;
    }

    public FunctionSSCData metadata() {
        return metadata;
    }

    public Optional<String> definition() {
        return Optional.ofNullable(definition);
    }

    public String name() {
        return name;
    }

    public ParserRuleContext context() {
        return context;
    }

    public Optional<SuperstructType> returnType() {
        return Optional.ofNullable(returnType);
    }

    @Override
    public String toString() {
        return "SS-Method {" + metadata() + " '" + header + "' (returns ss `" + returnType + "`)}";
    }
}
