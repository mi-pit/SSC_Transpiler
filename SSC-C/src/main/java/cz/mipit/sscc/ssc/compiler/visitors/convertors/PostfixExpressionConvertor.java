package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.ArraySuperstruct;
import cz.mipit.sscc.ssc.compiler.data.ss.Field;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.ss.TemplateMethod;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.Util;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
public class PostfixExpressionConvertor extends Convertor<SSCParser.PostfixExpressionContext> {
    private final Set<String> emittedMethodTemplates = new HashSet<>();

    private static final Set<Class<? extends SuperStruct>> ARRAY_TYPES = Set.of(
            ArraySuperstruct.class
    );

    public PostfixExpressionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.PostfixExpressionContext.class);
    }

    // todo: add helpful hints
    // instead of
    //  `Superstruct 'String' has no field called "apend"`
    // do
    //  `Superstruct 'String' has no field called "apend"; did you mean "append"?`

    @Override
    public String convert(SSCParser.PostfixExpressionContext ctx) {
        final TypedExpression typedExpression = convertRecursive(ctx);
        return typedExpression.expression();
    }

    // TODO? have this for every convertor
    private record TypedExpression(String expression, Optional<SuperstructVariable> superstructVariable) {
        private TypedExpression(String expression, Optional<SuperstructVariable> superstructVariable) {
            this.expression = Objects.requireNonNull(expression);
            this.superstructVariable = Objects.requireNonNull(superstructVariable);
        }
    }

    //    : primaryExpression
    //    | '__extension__'? '(' typeName ')' '{' (initializerList ','?)? '}'
    //    | postfixExpression '[' expression ']'
    //    | postfixExpression '(' argumentExpressionList? ')'
    //    | postfixExpression ('.' | '->') Identifier templateDispatchTypeArguments '(' argumentExpressionList? ')'
    //    | postfixExpression ('.' | '->') Identifier '(' argumentExpressionList? ')'
    //    | postfixExpression ('.' | '->') Identifier
    //    | postfixExpression ('.' | '->') '[' expression ']' // SSC: array ss items access
    //    | postfixExpression '++'
    //    | postfixExpression '--'
    //    ;
    private TypedExpression convertRecursive(SSCParser.PostfixExpressionContext ctx) {
        assert (ctx.LeftParen() == null) == (ctx.RightParen() == null);

        if (ctx.primaryExpression() != null) {
            final String primaryExpr = dispatcher.visit(ctx.primaryExpression());
            final Optional<SuperstructVariable> primarySSVar = getSuperstructPrimaryExpression(ctx);
            return new TypedExpression(primaryExpr, primarySSVar);
        }

        /* compound literal */
        if (ctx.typeName() != null) {
            // TODO: check private fields?, check type?
            return new TypedExpression(dispatcher.visitNonSSC(ctx), Optional.empty());
        }

        final TypedExpression prev = convertRecursive(ctx.postfixExpression());

        final Optional<ArrowOrDot> ad = ArrowOrDot.fromCtx(ctx);
        if (ad.isEmpty()) {
            return convertNonMethodCall(ctx, prev);
        }
        final ArrowOrDot arrowOrDot = ad.get();

        final Optional<SuperstructVariable> maybePrevSSVar = prev.superstructVariable();
        if (maybePrevSSVar.isEmpty()) {
            return new TypedExpression(
                    prev.expression() + getRestOfExpression(ctx),
                    Optional.empty()
            );
        }
        final SuperstructVariable ssVar = maybePrevSSVar.get();
        final SuperStruct ss = ssVar.getSuperstruct();

        if (isSpecialArrayAccess(ctx)) {
            if (ARRAY_TYPES.contains(ss.getClass())) {
                return convertArraySuperstructAccess(ctx, prev.expression(), ssVar, arrowOrDot);
            }

            throw dispatcher.getSSCLanguageException(
                    "Special array access `.[]` can only be used on array superstruct types",
                    ctx
            );
        }

        final String unqualifiedMethodName = dispatcher.visit(ctx.Identifier());

        // field access
        if (ctx.LeftParen() == null) {
            final String fieldAccessString = getFieldAccessOrThrowIfPrivate(ctx, ss, unqualifiedMethodName);
            return new TypedExpression(
                    fieldAccessString,
                    Optional.empty()
            );
        }

        final Optional<Field> maybeField = ss.findField(unqualifiedMethodName);
        final boolean isAField = maybeField.isPresent();

        final Optional<SuperstructMethod> maybeMethod = ss.findMethod(unqualifiedMethodName);
        final boolean isAMethod = maybeMethod.isPresent();

        final Optional<TemplateMethod> maybeTmpl = ss.findTemplateMethod(unqualifiedMethodName);
        final boolean isATemplateMethod = maybeTmpl.isPresent();

        if (!isAField && !isAMethod && !isATemplateMethod) {
            throw dispatcher.getSSCLanguageException(
                    "Trying to access an undeclared superstruct member '"
                    + ss.prettyName() + "::" + unqualifiedMethodName + "'",
                    ctx.Identifier()
            );
        }
        ensureExpressionPointerLevel(ssVar, ctx, arrowOrDot);

        if (isATemplateMethod) {
            return template(ctx, prev, unqualifiedMethodName, arrowOrDot, maybeTmpl.get());
        } else if (isAMethod) {
            return method(ctx, prev, maybeMethod.get(), arrowOrDot);
        } else {
            // field is a method (probably)
            return new TypedExpression(
                    prev.expression() + getRestOfExpression(ctx),
                    Optional.empty()
            );
        }
    }

    private static boolean isSpecialArrayAccess(SSCParser.PostfixExpressionContext ctx) {
        boolean doesntHaveIdent = ctx.Identifier() == null;

        if (doesntHaveIdent)
            assert Stream
                    .of(doesntHaveIdent, ctx.LeftBracket() != null, ctx.RightBracket() != null)
                    .reduce((fst, snd) -> fst == snd)
                    .orElse(true) : "Message in a bottle";

        return doesntHaveIdent;
    }

    private TypedExpression convertArraySuperstructAccess(
            final SSCParser.PostfixExpressionContext ctx,
            final String prevExpression,
            final SuperstructVariable arraySSVariable,
            final ArrowOrDot arrowOrDot
    ) {
        final String indexExpression = dispatcher.visit(ctx.expression());
        final SuperStruct ss = arraySSVariable.getSuperstruct();

        final String qualifiedMethodName = ss.qualifyName(ArraySuperstruct.INDEXER_METHOD_NAME);

        ensureExpressionPointerLevel(arraySSVariable, ctx, arrowOrDot);

        final String addressOf = arraySSVariable.getPointers().isEmpty() ? "&" : "";

        final String expressionDiagnostic = dispatcher.getLiteral(ctx);
        final String expressionDiagnosticEscaped = '"' + Util.escapeString(expressionDiagnostic) + '"';

        final String finalExpression = String.format(
                "( *%s( %s%s, %s, %s, %s ) )",
                qualifiedMethodName,
                addressOf,
                prevExpression,
                indexExpression,
                expressionDiagnosticEscaped, // acts as `#EXPR` in a macro expansion
                ctx.getStart().getLine()
        );
        final Optional<SuperstructVariable> optSSVar = ss
                .findMethod(ArraySuperstruct.INDEXER_METHOD_NAME)
                .flatMap(SuperstructMethod::returnType);
        return new TypedExpression(
                finalExpression,
                optSSVar
        );
    }

    private TypedExpression template(
            final SSCParser.PostfixExpressionContext ctx,
            final TypedExpression prev,
            final String methodName,
            final ArrowOrDot arrowOrDot,
            final TemplateMethod templateMethod
    ) {
        final SSCParser.TemplateDispatchTypeArgumentsContext typeArgsCtx = ctx.templateDispatchTypeArguments();
        try (final Template.Open tmpl = templateMethod.template().open()) {
            /* is a function definition, therefore there's only one */
            assert tmpl.iterator().hasNext();
            final SSCParser.TemplateDefinitionContext tmplCtx = tmpl.iterator().next();
            assert tmplCtx.functionDefinition() != null;

            assert methodName.equals(templateMethod.name());

            final String nameUnqualifiedMangled = TemplateDispatchConvertor.mangleFunctionName(methodName);
            final String nameUnqualifiedTyped = TemplateDispatchConvertor.typeSpecifyTemplateName(
                    nameUnqualifiedMangled,
                    typeArgsCtx
                            .typeArgument()
                            .stream()
                            .map(o -> TemplateDispatchConvertor.convertTypeArgumentToShorthand(dispatcher, o))
                            .toList()
            );

            if (!emittedMethodTemplates.contains(nameUnqualifiedTyped)) {
                emittedMethodTemplates.add(nameUnqualifiedTyped);
                visitTemplate(
                        tmplCtx,
                        ctx.templateDispatchTypeArguments(),
                        nameUnqualifiedTyped
                );
            }

            final String selfRef = buildExpressionToPassToMethod(
                    prev.expression(),
                    templateMethod.metadata().isPassedByCopy(),
                    arrowOrDot
            );

            assert prev.superstructVariable().isPresent();
            final String nameQualified = prev
                    .superstructVariable().get()
                    .getSuperstruct()
                    .qualifyName(nameUnqualifiedTyped);

            assert !selfRef.isEmpty();
            final String args = ctx.argumentExpressionList() != null
                    ? ", " + dispatcher.visit(ctx.argumentExpressionList()) + " "
                    : "";

            //    | postfixExpression ('.' | '->') Identifier templateDispatchTypeArguments '(' argumentExpressionList? ')'
            //    | postfixExpression ('.' | '->') Identifier '(' argumentExpressionList? ')'
            final SSCParser.DeclarationSpecifiersContext declSpecs = tmplCtx.functionDefinition()
                    .simpleDeclaration()
                    .declarationSpecifiers();
            final List<Pointer> pointers = Pointer.fromDeclarator(
                    dispatcher,
                    tmplCtx.functionDefinition().simpleDeclaration().declarator()
            );
            final Optional<SuperstructVariable> returnType = SuperstructMethod.getSuperstructReturnType(
                    dispatcher, declSpecs, pointers
            );
            return new TypedExpression(
                    String.format("%s(%s%s)", nameQualified, selfRef, args),
                    returnType
            );
        } finally {
            dispatcher.popReplacementsFrame();
        }
    }

    private TypedExpression method(
            final SSCParser.PostfixExpressionContext ctx,
            final TypedExpression prev,
            final SuperstructMethod method,
            final ArrowOrDot arrowOrDot
    ) {
        final String unqualifiedMethodName = method.name();
        assert prev.superstructVariable().isPresent();
        final SuperstructVariable ssVar = prev.superstructVariable().get();
        final SuperStruct ss = ssVar.getSuperstruct();
        final String qualifiedMethodName = ss.qualifyName(unqualifiedMethodName);

        final String selfRef = buildExpressionToPassToMethod(
                prev.expression(),
                method.metadata().isPassedByCopy(),
                arrowOrDot
        );

        final String args = ctx.argumentExpressionList() != null
                ? ", " + dispatcher.visit(ctx.argumentExpressionList()) + " "
                : "";

        return new TypedExpression(
                String.format("%s(%s%s)", qualifiedMethodName, selfRef, args),
                method.returnType()
        );
    }

    private static String buildExpressionToPassToMethod(
            final String expression,
            final boolean isPassedByCopy,
            final ArrowOrDot arrowOrDot
    ) {
        final String accessHelper;
        if (arrowOrDot == ArrowOrDot.Dot && !isPassedByCopy) {
            accessHelper = "&";
        } else if (arrowOrDot == ArrowOrDot.Arrow && isPassedByCopy) {
            accessHelper = "*";
        } else {
            accessHelper = "";
        }

        return accessHelper + expression;
    }


    private TypedExpression convertNonMethodCall(
            SSCParser.PostfixExpressionContext ctx,
            TypedExpression prev
    ) {
        if (ctx.PlusPlus() != null || ctx.MinusMinus() != null) {
            return new TypedExpression(dispatcher.visitNonSSC(ctx), prev.superstructVariable());
        }

        if (ctx.LeftParen() != null) {
            return new TypedExpression(
                    prev.expression() + getRestOfExpression(ctx),
                    prev.superstructVariable() // fixme? review if this is correct
            );
        }

        if (ctx.LeftBracket() == null)
            throw new AssertionError("Must be array access");

        final Optional<SuperstructVariable> ss = prev
                .superstructVariable()
                .map(SuperstructVariable::dereference);
        return new TypedExpression(
                prev.expression() + getRestOfExpression(ctx),
                ss
        );
    }

    //    : templateDispatch
    //    | (Identifier | templateDispatch) '::' Identifier
    //    | Identifier {this.LookupSymbol();}
    //    | constant
    //    | StringLiteral+
    //    | '(' expression ')'
    //    | genericSelection
    //    | lambdaFunction
    //    | switchExpression
    private Optional<SuperstructVariable> getSuperstructPrimaryExpression(SSCParser.PostfixExpressionContext ctx) {
        assert ctx.primaryExpression() != null;
        final SSCParser.PrimaryExpressionContext primaryExpression = ctx.primaryExpression();

        if (primaryExpression.DoubleColon() != null) {
            final String ssName = dispatcher.visit(primaryExpression.children.getFirst());
            final SuperStruct ss = dispatcher.state.getSuperstruct(ssName);
            if (ss == null) {
                return Optional.empty();
            }

            final String methodName = dispatcher.visit(primaryExpression.Identifier().getLast());
            final Optional<SuperstructMethod> mMethod = ss.findMethod(methodName);
            if (mMethod.isEmpty()) {
                throw dispatcher.getSSCLanguageException(
                        "Superstruct '" + ss.prettyName() + "' has no method called '" + methodName + "'",
                        primaryExpression
                );
            }
            final SuperstructMethod method = mMethod.get();
            return method.returnType();
        }

        if (!primaryExpression.Identifier().isEmpty()) {
            final String varName = dispatcher.visit(
                    primaryExpression.Identifier().getFirst()
            );
            return dispatcher.state.getSuperstructVariable(varName);
        }

        if (primaryExpression.expression() != null) {
            final String visited = dispatcher.visit(
                    primaryExpression.expression()
            );
            return dispatcher.state.getSuperstructVariable(visited);
        }

        return Optional.empty();
    }

    private enum ArrowOrDot {
        Arrow, Dot,
        ;

        private static Optional<ArrowOrDot> fromCtx(SSCParser.PostfixExpressionContext ctx) {
            return ctx.Arrow() != null ? Optional.of(Arrow)
                    : ctx.Dot() != null ? Optional.of(Dot)
                    : Optional.empty();
        }
    }


    private void visitTemplate(
            final SSCParser.TemplateDefinitionContext next,
            final SSCParser.TemplateDispatchTypeArgumentsContext typeArgsCtx,
            final String nameUnqualifiedTyped
    ) {
        Main.logger.printDebug(() -> "Visiting: '" + dispatcher.getLiteral(next.functionDefinition().simpleDeclaration()) + "'");

        final List<TerminalNode> identifiers = next.templateHeader().templateTypes().Identifier();
        final List<SSCParser.TypeArgumentContext> typeArgs = typeArgsCtx.typeArgument();
        if (identifiers.size() != typeArgs.size())
            throw new AssertionError();

        Main.logger.printDebug(() -> "idents: " + identifiers);
        Main.logger.printDebug(() -> "typeArgs: " + typeArgs.stream().map(dispatcher::getLiteral).toList());

        final Map<String, String> replacements = new HashMap<>();
        for (int i = 0; i < identifiers.size(); i++) {
            final TerminalNode ident = identifiers.get(i);
            final String key = dispatcher.visit(ident);

            final SSCParser.TypeArgumentContext typeArg = typeArgs.get(i);
            final String val = dispatcher.visit(typeArg);

            replacements.put(key, val);
        }

        dispatcher.pushReplacementsFrame();
        dispatcher.addReplacements(replacements);

        Main.logger.printDebug(() -> "Replacements:" + replacements);

        final TerminalNode methodNameIdentifier =
                next.functionDefinition().simpleDeclaration().declarator().directDeclarator().Identifier();
        Main.logger.printDebug(() -> "Old ident: " + dispatcher.getLiteral(methodNameIdentifier));
        Main.logger.printDebug(() -> "New ident: " + nameUnqualifiedTyped);

        dispatcher.addTerminalReplacement(
                methodNameIdentifier,
                nameUnqualifiedTyped
        );
        final String funcDef = dispatcher.visit(next.functionDefinition());

        dispatcher.removeTerminalReplacement(methodNameIdentifier);

        dispatcher.externalDeclarations.before().add(funcDef);
    }

    private String getFieldAccessOrThrowIfPrivate(
            final SSCParser.PostfixExpressionContext ctx,
            final SuperStruct superStruct,
            final String methodName
    ) {
        final Optional<Field> mField = superStruct.findField(methodName);
        if (mField.isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "No field named '" + methodName + "' in superstruct '" + superStruct.prettyName() + "'",
                    ctx
            );
        }

        assert mField.isPresent();
        final Field field = mField.get();
        if (isIllegallyAccessingPrivateMember(field.isPrivate(), superStruct.name())) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access private field '" + methodName + "' from outside the superstruct", ctx
            );
        }
        return dispatcher.visitNonSSC(ctx);
    }

    private boolean isIllegallyAccessingPrivateMember(
            final boolean isPrivate,
            final String ssName
    ) {
        final Optional<SuperStruct> currentSS = dispatcher.state.currentSuperstruct();
        if (isPrivate && (currentSS.isEmpty() || !currentSS.get().name().equals(ssName))) {
            return true;
        }
        return false;
    }

    private String getRestOfExpression(SSCParser.PostfixExpressionContext ctx) {
        return ctx.children
                .subList(1, ctx.children.size())
                .stream()
                .map(dispatcher::visit)
                .collect(Collectors.joining());
    }

    private void ensureExpressionPointerLevel(
            final SuperstructVariable ssVar,
            final SSCParser.PostfixExpressionContext ctx,
            final ArrowOrDot arrowOrDot
    ) {
        final int ptrLvl = ssVar.getPointers().size();

        if (arrowOrDot == ArrowOrDot.Dot && ptrLvl != 0) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access non-local superstruct variable using '.'",
                    ctx.Dot()
            );
        }

        if (arrowOrDot == ArrowOrDot.Arrow && ptrLvl != 1) {
            final String hintString;
            if (ptrLvl == 0) {
                hintString = "(use '.')";
            } else {
                hintString = "(dereference with " + "*".repeat(ptrLvl) + ")";
            }
            throw dispatcher.getSSCLanguageException(
                    "Variable '" + ssVar.getIdentifier() + "' is not a pointer to struct " + hintString,
                    ctx
            );
        }
    }
}
