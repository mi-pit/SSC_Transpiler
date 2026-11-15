package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

public class PrimaryExpressionConvertor extends AbstractConvertor<SSCParser.PrimaryExpressionContext> {
    public PrimaryExpressionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.PrimaryExpressionContext.class);
    }

    @Override
    public String convert(SSCParser.PrimaryExpressionContext ctx) {
        if ("__func__".equals(dispatcher.getLiteral(ctx))) {
            return "\"" + dispatcher.getCurrentFunctionName().pretty() + "\"" + "/* __func__ */";
        }

        if (ctx.DoubleColon() != null) {
            return convertDoubleColon(ctx);
        }
        if (ctx.selfReferenceMemberAccess() != null) {
            return convertDot(ctx);
        }
        return dispatcher.visitSuper(ctx);
    }

    private String convertDot(SSCParser.PrimaryExpressionContext ctx) {
        final SSCParser.SelfReferenceMemberAccessContext designator = ctx.selfReferenceMemberAccess();
        assert (designator.LeftParen() == null) == (designator.RightParen() == null);

        final Optional<SuperStruct> optCurrentSS = dispatcher.state.currentSuperstruct();
        if (optCurrentSS.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access superstruct member outside of superstruct methods", ctx
            );
        }
        final SuperStruct superstruct = optCurrentSS.get();

        final String qualifiedName = getQualifiedName(designator, superstruct);
        final String params = getCallParameters(designator);

        final String wholeExpression = qualifiedName + params;

        return wholeExpression;
    }

    private String getQualifiedName(
            final SSCParser.SelfReferenceMemberAccessContext designator,
            final SuperStruct superstruct
    ) {
        final TerminalNode ident = designator.Identifier();
        final String identText = dispatcher.visit(ident);

        Objects.requireNonNull(identText);
        assert SSCCUtil.Text.verifyStringCanBeIdentifier(identText).isEmpty();

        if (designator.LeftParen() != null) {
            final Optional<SuperstructMethod> optMethod = superstruct.findMethod(identText);
            if (optMethod.isPresent()) {
                final SuperstructMethod method = optMethod.get();
                final String unqualifiedName = method.name();

                return superstruct.qualifyName(unqualifiedName);
            }
            // if not method, could still be field
        }

        if (superstruct.findField(identText).isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Superstruct '" + superstruct.name() + "' has no field called \"" + identText + "\"", designator
            );
        }

        final Optional<SuperstructVariable> optSSVar = dispatcher.state.getSuperstructVariable("this");
        assert optSSVar.isPresent();
        final SuperstructVariable ssVar = optSSVar.get();

        final boolean isCopy = ssVar.getPointers().isEmpty();

        final String thisAccessor = isCopy ? "." : "->";
        return "this" + thisAccessor + identText;
    }

    private String getCallParameters(SSCParser.SelfReferenceMemberAccessContext designator) {
        final String callParams;
        if (designator.LeftParen() != null) {
            final SSCParser.ArgumentExpressionListContext argsCtx = designator.argumentExpressionList();
            final String _args = argsCtx != null
                    ? " this, " + dispatcher.visit(argsCtx) + " "
                    : " this ";
            callParams = "(" + _args + ")";
        } else {
            callParams = "";
        }
        return callParams;
    }

    private String convertDoubleColon(SSCParser.PrimaryExpressionContext ctx) {
        Main.logger.printDebug(() -> "Double colon in '" + dispatcher.getLiteral(ctx) + "'");

        if (ctx.Identifier().isEmpty() || ctx.Identifier().size() > 2) {
            throw dispatcher.getSSCLanguageException(
                    "Invalid number of identifiers; expected one, got " + ctx.Identifier().size(),
                    ctx.Identifier().isEmpty() ? ctx : ctx.Identifier().getLast()
            );
        }

        final int identIdx;
        final String superstructName;
        final ParseTree firstChildCtx; // exception arg
        if (ctx.templateDispatch() != null) {
            superstructName = dispatcher.visit(ctx.templateDispatch());
            identIdx = 0;
            firstChildCtx = ctx.templateDispatch();
        } else {
            superstructName = dispatcher.visit(ctx.Identifier().getFirst());
            identIdx = 1;
            firstChildCtx = ctx.Identifier().getFirst();
        }

        if (ctx.Identifier().size() != identIdx + 1) {
            throw dispatcher.getSSCLanguageException(
                    "Invalid number of identifiers; expected " + (identIdx + 1) + ", got " + ctx.Identifier().size(),
                    ctx.Identifier().isEmpty() ? ctx : ctx.Identifier().getLast()
            );
        }
        final String superstructMethodName = dispatcher.visit(ctx.Identifier().getLast());

        final SuperStruct superstruct = dispatcher.state.getSuperstruct(superstructName);
        if (superstruct == null) {
            Main.logger.printDebug(
                    () -> "Superstruct '" + superstructName + "' not found. " +
                          "Available superstructs: " + dispatcher.state.visibleSuperstructs()
                                  .stream()
                                  .map(SuperStruct::name)
                                  .collect(Collectors.joining(", "))
            );
            throw dispatcher.getSSCLanguageException(
                    "Could not find superstruct '" + superstructName + "'",
                    firstChildCtx
            );
        }

        verifyStaticCall(ctx, superstruct, superstructName, superstructMethodName);

        return superstruct.qualifyName(superstructMethodName);
    }

    private void verifyStaticCall(
            final ParserRuleContext ctx,
            final SuperStruct superstruct,
            final String className,
            final String methodName
    ) {
        if (!className.equals(superstruct.name()))
            throw new AssertionError();

        final Optional<SuperstructMethod> maybeMethod = superstruct.findMethod(methodName);
        if (maybeMethod.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Superstruct '" + className
                    + "' has no method called '" + methodName
                    + "'",
                    ctx
            );
        }
        final SuperstructMethod method = maybeMethod.get();

        if (method.metadata().isPrivate()) {
            Main.logger.printDebug(() -> "Method '" + methodName + "' is private. Going to check if it may be used here...");

            final Optional<SuperStruct> maybeCurrentSS = dispatcher.state.currentSuperstruct();
            final boolean isntInsideThatSS = maybeCurrentSS.isEmpty() || !maybeCurrentSS.get().name().equals(className);

            if (isntInsideThatSS) {
                throw dispatcher.getSSCLanguageException(
                        "Cannot access private static method '" + methodName + "' from outside the superstruct",
                        ctx
                );
            }
        }
    }
}
