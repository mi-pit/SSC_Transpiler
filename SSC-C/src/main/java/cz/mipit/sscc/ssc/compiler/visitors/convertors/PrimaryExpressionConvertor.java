package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.Field;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.CompilerState;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.Util;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

public class PrimaryExpressionConvertor extends Convertor<SSCParser.PrimaryExpressionContext> {

    private static final String DYNSTR_CLASSNAME = "String";
    private static final String STRVIEW_CLASSNAME = "StrView";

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
        if (ctx.KW__func__() != null) {
            final CompilerState.FunctionName functionName = dispatcher
                    .getCurrentFunctionName()
                    .orElseThrow(() -> dispatcher.getSSCLanguageException(
                            "Not in a function", ctx
                    ));
            final String pretty = functionName.pretty();
            return TypedExpression.nonSuperstruct(
                    "\"" + Util.escapeString(pretty) + "\"" + "/* __func__ */"
            );
        }

        if (ctx.superstructMethodReference() != null) {
            return convertDoubleColon(ctx);
        }
        if (ctx.selfReferenceMemberAccess() != null) {
            return convertDotDesignator(ctx);
        }
        if (ctx.PrefixedStringLiteral() != null) {
            return convertStringLiteral(ctx);
        }

        {
            final TerminalNode identifier = ctx.Identifier();
            if (identifier != null) {
                final String identText = dispatcher.visit(identifier).expression();
                final Optional<SuperstructType> optSSVar = dispatcher.state.getSuperstructVariable(identText);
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

    private TypedExpression convertStringLiteral(SSCParser.PrimaryExpressionContext ctx) {
        final TerminalNode stringLiteralNode = ctx.PrefixedStringLiteral();

        final String stringLiteralRaw = dispatcher.visit(stringLiteralNode).expression();

        final int idxOfStringStart = stringLiteralRaw.indexOf('"');
        assert idxOfStringStart == 1; // for now at least
        final String stringType = stringLiteralRaw.substring(0, idxOfStringStart);
        final String stringLiteral = stringLiteralRaw.substring(idxOfStringStart);

        final String classname;
        if ("d".equals(stringType))
            classname = DYNSTR_CLASSNAME;
        else if ("v".equals(stringType))
            classname = STRVIEW_CLASSNAME;
        else
            throw new UnsupportedOperationException();

        final SuperStruct ss = dispatcher.state
                .getSuperstruct(classname)
                .orElseThrow(() -> dispatcher.getSSCLanguageException(
                        "Cannot use the '" + classname + "' superstruct without including its header",
                        ctx
                ));

        final Optional<SuperstructMethod> optMethod = ss.findMethod("_from_literal");
        if (optMethod.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "[INTERNAL] ssclib's string superstruct '" + classname + "' has no constructor",
                    ctx
            );
        }
        final SuperstructMethod method = optMethod.get();

        assert method.metadata().isPrivate();
        assert method.metadata().isMeta();

        final String qualifiedMethodName = ss.qualifyName(method.name());

        final String methodCall = String.format(
                "%s( sizeof( %s ) - 1, %s /* from prefixed string literal */ )",
                qualifiedMethodName,
                stringLiteral,
                stringLiteral
        );

        return TypedExpression.superstruct(
                methodCall,
                SuperstructType.variable(
                        ss,
                        Pointer.none(),
                        null
                )
        );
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

        final TerminalNode ident = designator.Identifier();
        final String identText = dispatcher.visit(ident).expression();

        Objects.requireNonNull(identText);
        assert Util.Text.verifyStringCanBeIdentifier(identText).isEmpty();

        final String qualifiedName;
        final SuperstructMethod method;

        /* private String getQualifiedNameFromDotDesignator */
        {
            final Optional<SuperstructMethod> optMethod = superstruct.findMethod(identText);
            if (designator.LeftParen() != null && optMethod.isPresent()) {
                method = optMethod.get();
                qualifiedName = superstruct.qualifyName(method.name());
                // if not method, could still be field
            } else {
                if (superstruct.findField(identText).isEmpty()) {
                    throw dispatcher.getSSCLanguageException(
                            "Superstruct '" + superstruct.name() + "' has no member called \"" + identText + "\"",
                            designator
                    );
                }

                final Optional<SuperstructType> optSSVar = dispatcher.state.getSuperstructVariable("this");
                if (optSSVar.isEmpty())
                    throw new AssertionError("Superstruct method must contain a `this` variable");

                final boolean isCopy = optSSVar.get().getPointers().isEmpty();

                final String thisAccessor = isCopy ? "." : "->";

                qualifiedName = "this" + thisAccessor + identText;
                method = null;
            }
        }

        final String params = getCallParameters(designator, method);
        Main.logger.printDebug(
                () -> "From '" + dispatcher.getCurrentFunctionName().map(CompilerState.FunctionName::pretty).orElse("")
                      + "';\n" +
                      "    " + dispatcher.state.getCurrentFunctionSSCData() + "\n" +
                      "calling '" + qualifiedName + "';\n" +
                      "params='" + params + "'\n"
        );

        final String wholeExpression = qualifiedName + params;

        final Optional<SuperstructType> v = superstruct
                .findField(identText)
                .flatMap(Field::getSuperstructVariable);

        return TypedExpression.maybeSuperstruct(wholeExpression, v);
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

        final Optional<SuperstructType> optVar = dispatcher.state.getSuperstructVariable("this");
        if (optVar.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "No variable called \"this\" in superstruct method",
                    ctx
            );
        }
        final SuperstructType thisVar = optVar.get();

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

        final SuperStruct superstruct = dispatcher.state
                .getSuperstruct(superstructName)
                .orElseThrow(() -> {
                    Main.logger.printDebug(
                            () -> "Superstruct '" + superstructName + "' not found. " +
                                  "Available superstructs: " + dispatcher.state.visibleSuperstructs()
                                          .stream()
                                          .map(SuperStruct::name)
                                          .map(s -> "\"" + s + "\"")
                                          .collect(Collectors.joining(", "))
                    );
                    return dispatcher.getSSCLanguageException(
                            "Could not find superstruct '" + superstructName + "'",
                            firstChildCtx
                    );
                });

        final String method = superstruct.qualifyName(superstructMethodName);
        final Optional<SuperstructType> v = verifyStaticCallAndGetReturnType(
                ctx,
                superstruct,
                superstructMethodName
        );

        return TypedExpression.maybeSuperstruct(method, v);
    }

    private Optional<SuperstructType> verifyStaticCallAndGetReturnType(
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

        return method.returnType().map(SuperstructType::toFunction);
    }
}
