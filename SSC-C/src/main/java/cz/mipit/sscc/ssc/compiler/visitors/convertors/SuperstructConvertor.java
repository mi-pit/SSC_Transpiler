package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Optional;

public class SuperstructConvertor extends Convertor<SSCParser.SuperStructSpecifierContext> {
    public SuperstructConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SuperStructSpecifierContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.SuperStructSpecifierContext ctx) {
        final TerminalNode identifier = ctx.Identifier();
        final String thisSSName = dispatcher.visit(identifier).expression();
        final String prettyName = SSCCUtil.getPrettyName(dispatcher, identifier);

        dispatcher.state.registerSuperstructIfNotDefined(
                thisSSName,
                prettyName,
                ctx
        );

        if (ctx.superStructBody() == null) {
            return dispatcher.visitSuper(ctx);
        }

        assert dispatcher.state.getSuperstruct(thisSSName).isPresent();
        final SuperStruct superStruct = dispatcher.state
                .getSuperstruct(thisSSName)
                .get(); // ok; registered in this method

        Main.logger.printDebug("Entering superstruct body: " + superStruct.prettyName());

        dispatcher.state.pushSuperstruct(superStruct, ctx);

        for (SSCParser.SuperStructMemberContext memberCtx : ctx.superStructBody().superStructMember()) {
            if (memberCtx.declaration() != null && superStruct.isDefined()) {
                throw dispatcher.getSSCCallbackException(
                        "Fields of superstruct '" + superStruct.prettyName() + "' are already defined ",
                        memberCtx,
                        superStruct.definitionContexts().getFirst()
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

        final String structDefinition;
        if (superStruct.isDefined()) {
            structDefinition = "";
        } else {
            superStruct.setDefinedInDefinition(ctx);
            structDefinition = superStruct.emitStructDefinition();
        }

        final String methodDeclarations = superStruct.emitMethodDeclarations();
        final String methodDefinitions = superStruct.emitMethodDefinitions(
                fnDef -> dispatcher.getSSCLanguageException(
                        "Method '" + fnDef.name() + "' in superstruct '" + thisSSName + "' is not defined.",
                        fnDef.context()
                )
        );

        dispatcher.externalDeclarations.before().add("""
                /* SuperstructSpecifier -- definition; START */
                %s
                /* SuperstructSpecifier -- definition; END */
                """.formatted(structDefinition + ";")
        );
        dispatcher.externalDeclarations.before().add("""
                /* SuperstructSpecifier -- method declarations; START */
                %s
                /* SuperstructSpecifier -- method declarations; END */
                """.formatted(methodDeclarations)
        );

        dispatcher.externalDeclarations.after().add(
                """
                        /* SuperstructSpecifier -- method definitions; START */
                        %s
                        /* SuperstructSpecifier -- method definitions; END */
                        """.formatted(methodDefinitions)
        );

        registerDestructor(dispatcher, ctx.superstructDestructorSpecifier(), superStruct);

        assert superStruct.isComplete();

        if (dispatcher.state.isInATemplate()) {
            // superstruct-specifier in a template definition should be
            return TypedExpression.empty();
        }

        return TypedExpression.nonSuperstruct(
                superStruct.emitStructSpecifier()
        );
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
                "Superstruct '" + ss.prettyName() + "' has a destructor \"" + dispatcher.getLiteral(destructorCtx) + "\""
        );

        final String methodName = dispatcher.visit(destructorCtx.Identifier()).expression();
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
}
