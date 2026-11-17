package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.tmpl.ReplacementsFrame;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;

public class SuperstructConvertor extends AbstractConvertor<SSCParser.SuperStructSpecifierContext> {
    public SuperstructConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SuperStructSpecifierContext.class);
    }

    @Override
    public String convert(SSCParser.SuperStructSpecifierContext ctx) {
        final TerminalNode identifier = ctx.Identifier();
        final String thisSSName = dispatcher.visit(identifier);
        final String prettyName = getPrettyName(identifier);

        dispatcher.state.registerSuperstructIfNotDefined(
                thisSSName,
                prettyName,
                ctx
        );

        if (ctx.superStructBody() == null) {
            return dispatcher.visitSuper(ctx);
        }

        final SuperStruct superStruct = Objects.requireNonNull(
                dispatcher.state.getSuperstruct(thisSSName)
        );
        Main.logger.printDebug("Entering superstruct body: " + superStruct.prettyName());

        dispatcher.state.pushSuperstruct(superStruct, ctx);

        for (SSCParser.SuperStructMemberContext memberCtx : ctx.superStructBody().superStructMember()) {
            if (memberCtx.declaration() != null && superStruct.isDefined()) {
                throw dispatcher.getSSCLanguageException(
                        "Expected function definition",
                        memberCtx
                );
            }

            dispatcher.visit(memberCtx);
        }
        if (superStruct.fields().isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Superstruct has no member fields", ctx
            );
        }

        dispatcher.state.popSuperstruct();

        final String structDeclaration = superStruct.emitStructSpecifier() + ";\n";

        final String structDefinition;
        if (superStruct.isDefined()) {
            structDefinition = "";
        } else {
            if (!superStruct.setDefinedInDefinition())
                throw new AssertionError();
            structDefinition = superStruct.emitStructDefinition();
        }

        final String methodDeclarations = superStruct.emitMethodDeclarations();
        final String methodDefinitions = superStruct.emitMethodDefinitions(
                fnDef -> dispatcher.getSSCLanguageException(
                        "Method '" + fnDef.name() + "' in superstruct '" + thisSSName + "' is not defined.",
                        fnDef.context()
                )
        );

        dispatcher.addExternalDeclarationToEmitBefore("""
                /* SuperstructSpecifier -- definition; START */
                %s
                /* SuperstructSpecifier -- definition; END */
                """.formatted(structDefinition)
        );
        dispatcher.addExternalDeclarationToEmitBefore("""
                /* SuperstructSpecifier -- method declarations; START */
                %s
                /* SuperstructSpecifier -- method declarations; END */
                """.formatted(methodDeclarations)
        );

        dispatcher.addExternalDeclarationToEmitAfter(
                """
                        /* SuperstructSpecifier -- method definitions; START */
                        %s
                        /* SuperstructSpecifier -- method definitions; END */
                        """.formatted(methodDefinitions)
        );

        assert superStruct.isComplete();

        registerDestructor(dispatcher, ctx.superstructDestructorSpecifier(), superStruct);

        return structDeclaration;
    }

    public static void registerDestructor(
            VisitorDispatcher dispatcher,
            final SSCParser.SuperstructDestructorSpecifierContext destructorCtx,
            SuperStruct ss
    ) {
        if (destructorCtx == null) {
            return;
        }

        Main.logger.printDebug(() ->
                "Superstruct '" + ss.prettyName() + "' has a destructor \"" + dispatcher.getLiteral(destructorCtx) + "\"");

        final String methodName = dispatcher.visit(destructorCtx.Identifier());
        final Optional<SuperstructMethod> maybeMethod = ss.findMethod(methodName);
        if (maybeMethod.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Superstruct '" + ss.prettyName() + "' has no method called \"" + methodName + "\"",
                    destructorCtx
            );
        }

        ss.setDestructor(
                maybeMethod.get()
        );
    }

    private String getPrettyName(TerminalNode identifier) {
        final String literal = dispatcher.getLiteral(identifier);
        final StringBuilder builder = new StringBuilder(literal);
        if (dispatcher.state.isInATemplate()) {
            for (final ReplacementsFrame replacementFrame : dispatcher.getReplacementsStack()) {
                final StringJoiner tmplJoiner = new StringJoiner(", ", "<", ">");
                for (final Map.Entry<String, String> repl : replacementFrame) {
                    tmplJoiner.add(repl.getKey());
                }
                builder.append(tmplJoiner);
            }
        }
        return builder.toString();
    }
}
