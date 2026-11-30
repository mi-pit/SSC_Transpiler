package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

public class PrimaryExpressionConvertor extends Convertor<SSCParser.PrimaryExpressionContext> {
    public PrimaryExpressionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.PrimaryExpressionContext.class);
    }

    // primaryExpression
    //    : templateDispatch
    //    | superstructMethodReference
    //    | selfReferenceMemberAccess
    //    | Identifier {this.LookupSymbol();}
    //    | constant
    //    | StringLiteral+
    //    | '(' expression ')'
    //    | genericSelection
    //    | lambdaFunction
    //    | switchExpression
    //    | '__func__'
    //    | '__FUNCTION__'
    //    | '__PRETTY_FUNCTION__'
    //    | '__extension__'? '(' compoundStatement ')'
    //    | '__builtin_va_arg' '(' unaryExpression ',' typeName ')'
    //    | '__builtin_offsetof' '(' typeName ',' unaryExpression ')'
    //    | '__builtin_choose_expr' '(' unaryExpression ',' unaryExpression ',' unaryExpression ')'
    //    | '__builtin_types_compatible_p' '(' typeName ',' typeName ')'
    //    | '__builtin_tgmath' '(' exprList ')'
    //    | '__builtin_complex' '(' assignmentExpression ',' assignmentExpression ')'
    @Override
    public TypedExpression convert(SSCParser.PrimaryExpressionContext ctx) {
        if ("__func__".equals(dispatcher.getLiteral(ctx))) {
            return TypedExpression.nonSuperstruct("\"" + dispatcher.getCurrentFunctionName().pretty() + "\"" + "/* __func__ */");
        }

        if (ctx.superstructMethodReference() != null) {
            return convertDoubleColon(ctx);
        }
        if (ctx.selfReferenceMemberAccess() != null) {
            return convertDotDesignator(ctx);
        }

        {
            final TerminalNode identifier = ctx.Identifier();
            if (identifier != null) {
                final String identText = dispatcher.visit(identifier).expression();
                final Optional<SuperstructVariable> optSSVar = dispatcher.state.getSuperstructVariable(identText);
                return TypedExpression.maybeSuperstruct(identText, optSSVar);
            }
        }

        {
            final SSCParser.ExpressionContext expressionCtx = ctx.expression();
            if (expressionCtx != null) {
                final TypedExpression typed = dispatcher.visit(expressionCtx);
                return TypedExpression.maybeSuperstruct(
                        "(" + typed.expression() + ")",
                        typed.superstructVariable()
                );
            }
        }

        return dispatcher.visitSuper(ctx);
    }


    private TypedExpression convertDotDesignator(SSCParser.PrimaryExpressionContext ctx) {
        final SSCParser.SelfReferenceMemberAccessContext designator = ctx.selfReferenceMemberAccess();
        assert (designator.LeftParen() == null) == (designator.RightParen() == null);

        final Optional<SuperStruct> optCurrentSS = dispatcher.state.currentSuperstruct();
        if (optCurrentSS.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access superstruct member outside of superstruct methods", ctx
            );
        }
        final SuperStruct superstruct = optCurrentSS.get();

        String result = null;
        boolean finished = false;
        final TerminalNode ident = designator.Identifier();
        final String identText = dispatcher.visit(ident).expression();

        Objects.requireNonNull(identText);
        assert SSCCUtil.Text.verifyStringCanBeIdentifier(identText).isEmpty();

        SuperstructMethod method = null;
        if (designator.LeftParen() != null) {
            final Optional<SuperstructMethod> optMethod = superstruct.findMethod(identText);
            if (optMethod.isPresent()) {
                method = optMethod.get();
                final String unqualifiedName = method.name();

                result = superstruct.qualifyName(unqualifiedName);
                finished = true;
            }
            // if not method, could still be field
        }
        if (!finished) {
            if (superstruct.findField(identText).isEmpty()) {
                throw dispatcher.getSSCLanguageException(
                        "Superstruct '" + superstruct.prettyName() + "' has no field called \"" + identText + "\"",
                        designator
                );
            }

            final Optional<SuperstructVariable> optSSVar = dispatcher.state.getSuperstructVariable("this");
            assert optSSVar.isPresent();
            final SuperstructVariable ssVar = optSSVar.get();

            final boolean isCopy = ssVar.getPointers().isEmpty();

            final String thisAccessor = isCopy ? "." : "->";
            result = "this" + thisAccessor + identText;
        }

        final String qualifiedName = result;
        final String params = getCallParameters(designator, method);
        Main.logger.printDebug(() -> "From '" + dispatcher.getCurrentFunctionName().pretty() + "';\n" +
                                     "    " + dispatcher.state.getCurrentFunctionSSCData() + "\n" +
                                     "calling '" + qualifiedName + "';\n" +
                                     "params='" + params + "'\n");

        final String wholeExpression = qualifiedName + params;

        final Optional<SuperstructVariable> v = Optional.empty();
        // todo:
//                superstruct
//                    .findField(identText)
//                    .map(f -> f.getType...);

        return TypedExpression.maybeSuperstruct(wholeExpression, v);
    }

    private String getQualifiedNameFromDotDesignator(
            final SSCParser.SelfReferenceMemberAccessContext designator,
            final SuperStruct superstruct
    ) {
        final TerminalNode ident = designator.Identifier();
        final String identText = dispatcher.visit(ident).expression();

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
                    "Superstruct '" + superstruct.prettyName() + "' has no field called \"" + identText + "\"",
                    designator
            );
        }

        final Optional<SuperstructVariable> optSSVar = dispatcher.state.getSuperstructVariable("this");
        assert optSSVar.isPresent();
        final SuperstructVariable ssVar = optSSVar.get();

        final boolean isCopy = ssVar.getPointers().isEmpty();

        final String thisAccessor = isCopy ? "." : "->";
        return "this" + thisAccessor + identText;
    }

    private String getCallParameters(
            final SSCParser.SelfReferenceMemberAccessContext ctx,
            final SuperstructMethod method
    ) {
        if (ctx.LeftParen() == null) {
            return "";
        }
        final SSCParser.ArgumentExpressionListContext argsCtx = ctx.argumentExpressionList();
        final String argsVisited = argsCtx != null
                ? dispatcher.visit(argsCtx).expression()
                : "";

        final Optional<SuperstructVariable> optVar = dispatcher.state.getSuperstructVariable("this");
        if (optVar.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "No variable called \"this\" in superstruct method",
                    ctx
            );
        }
        final SuperstructVariable thisVar = optVar.get();

        final boolean shouldTakeAddress;
        final boolean shouldDereference;
        if (method == null) {
            shouldTakeAddress = false;
            shouldDereference = false;
        } else {
            if (method.metadata().isPassedByCopy()) {
                shouldTakeAddress = false;
                shouldDereference = !thisVar.getPointers().isEmpty();
            } else {
                if (thisVar.getPointers().isEmpty()) {
                    shouldTakeAddress = true;
                } else {
                    shouldTakeAddress = false;
                }
                shouldDereference = false;
            }
        }

        final String _this = (shouldTakeAddress ? "&"
                : shouldDereference ? "*"
                : "") + "this";

        final String allArgs = !argsVisited.isEmpty()
                ? _this + ", " + argsVisited
                : _this;

        return "( " + allArgs + " )";
    }

    private TypedExpression convertDoubleColon(SSCParser.PrimaryExpressionContext _ctx) {
        final SSCParser.SuperstructMethodReferenceContext ctx = _ctx.superstructMethodReference();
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
            superstructName = dispatcher.visit(ctx.templateDispatch()).expression();
            identIdx = 0;
            firstChildCtx = ctx.templateDispatch();
        } else {
            superstructName = dispatcher.visit(ctx.Identifier().getFirst()).expression();
            identIdx = 1;
            firstChildCtx = ctx.Identifier().getFirst();
        }

        if (ctx.Identifier().size() != identIdx + 1) {
            throw dispatcher.getSSCLanguageException(
                    "Invalid number of identifiers; expected " + (identIdx + 1) + ", got " + ctx.Identifier().size(),
                    ctx.Identifier().isEmpty() ? ctx : ctx.Identifier().getLast()
            );
        }
        final String superstructMethodName = dispatcher.visit(ctx.Identifier().getLast()).expression();

        final SuperStruct superstruct = dispatcher.state.getSuperstruct(superstructName);
        if (superstruct == null) {
            Main.logger.printDebug(
                    () -> "Superstruct '" + superstructName + "' not found. " +
                          "Available superstructs: " + dispatcher.state.visibleSuperstructs()
                                  .stream()
                                  .map(SuperStruct::name)
                                  .map(s -> "\"" + s + "\"")
                                  .collect(Collectors.joining(", "))
            );
            throw dispatcher.getSSCLanguageException(
                    "Could not find superstruct '" + superstructName + "'",
                    firstChildCtx
            );
        }

        final String method = superstruct.qualifyName(superstructMethodName);
        final Optional<SuperstructVariable> v = verifyStaticCallAndGetReturnType(
                ctx,
                superstruct,
                superstructMethodName
        );

        return TypedExpression.maybeSuperstruct(method, v);
    }

    private Optional<SuperstructVariable> verifyStaticCallAndGetReturnType(
            final ParserRuleContext ctx,
            final SuperStruct superstruct,
            final String methodName
    ) {
        final Optional<SuperstructMethod> maybeMethod = superstruct.findMethod(methodName);
        if (maybeMethod.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Superstruct '" + superstruct.prettyName()
                    + "' has no method called '" + methodName
                    + "'",
                    ctx
            );
        }
        final SuperstructMethod method = maybeMethod.get();

        if (method.metadata().isPrivate()) {
            Main.logger.printDebug(() -> "Method '" + methodName + "' is private. Going to check if it may be used here...");

            final Optional<SuperStruct> maybeCurrentSS = dispatcher.state.currentSuperstruct();
            final boolean isntInsideThatSS = maybeCurrentSS.isEmpty() || !maybeCurrentSS.get().name().equals(superstruct.name());

            if (isntInsideThatSS) {
                throw dispatcher.getSSCLanguageException(
                        "Cannot access private static method '" + methodName + "' from outside the superstruct",
                        ctx
                );
            }
        }

        return method.returnType().map(SuperstructVariable::toFunction);
    }
}
