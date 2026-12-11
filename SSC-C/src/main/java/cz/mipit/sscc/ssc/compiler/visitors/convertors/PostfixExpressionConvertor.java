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
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.Util;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class PostfixExpressionConvertor extends Convertor<SSCParser.PostfixExpressionContext> {
    private final Set<String> emittedMethodTemplates = new HashSet<>();

    private static final Set<Class<? extends SuperStruct>> ARRAY_TYPES = Set.of(
            ArraySuperstruct.class
    );

    public PostfixExpressionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.PostfixExpressionContext.class);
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
    @Override
    public TypedExpression convert(SSCParser.PostfixExpressionContext ctx) {
        assert (ctx.LeftParen() == null) == (ctx.RightParen() == null);

        if (ctx.primaryExpression() != null) {
            return dispatcher.visit(ctx.primaryExpression());
        }

        /* compound literal */
        if (ctx.typeName() != null) {
            // TODO: check type?
            return dispatcher.visitSuper(ctx);
        }

        final TypedExpression prev = convert(ctx.postfixExpression());

        final Optional<ArrowOrDot> ad = ArrowOrDot.fromCtx(ctx);
        if (ad.isEmpty()) {
            return convertNonMethodCall(ctx, prev);
        }
        final ArrowOrDot arrowOrDot = ad.get();

        final Optional<SuperstructType> maybePrevSSVar = prev.superstructVariable();
        if (maybePrevSSVar.isEmpty()) {
            return TypedExpression.maybeSuperstruct(
                    prev.expression() + getRestOfExpression(ctx),
                    Optional.empty()
            );
        }
        final SuperstructType ssVar = maybePrevSSVar.get();
        final SuperStruct ss = ssVar.getSuperstruct();

        if (isSpecialArrayAccess(ctx)) {
            Main.logger.printDebug(() -> "Found special array access `" + dispatcher.getLiteral(ctx) + "`");
            if (ARRAY_TYPES.contains(ss.getClass())) {
                return convertArraySuperstructAccess(ctx, prev.expression(), ssVar, arrowOrDot);
            }

            throw dispatcher.getSSCLanguageException(
                    "Special array access `.[]` can only be used on array superstruct types",
                    ctx
            );
        }

        final String unqualifiedMethodName = dispatcher.visit(ctx.Identifier()).expression();

        if (ss.getClass() == ArraySuperstruct.class && "len".equals(unqualifiedMethodName)) {
            if (ctx.LeftParen() != null) {
                throw dispatcher.getSSCLanguageException(
                        "array<T>::len is not a method",
                        ctx.LeftParen()
                );
            }
            final TypedExpression arrayLen = TypedExpression.arrayLen(
                    dispatcher.visitSuper(ctx).expression(),
                    ss
            );
            return arrayLen;
        }

        // field access
        if (ctx.LeftParen() == null) {
            return getFieldAccessOrThrowIfPrivate(ctx, ss, unqualifiedMethodName);
        }

        final Optional<Field> maybeField = ss.findField(unqualifiedMethodName);
        final boolean isAField = maybeField.isPresent();

        final Optional<SuperstructMethod> maybeMethod = ss.findMethod(unqualifiedMethodName);
        final boolean isAMethod = maybeMethod.isPresent();

        final Optional<TemplateMethod> maybeTmpl = ss.findTemplateMethod(unqualifiedMethodName);
        final boolean isATemplateMethod = maybeTmpl.isPresent();

        if (!isAField && !isAMethod && !isATemplateMethod) {
            throw noSuchMemberException(ctx, unqualifiedMethodName, ss, true);
        }
        ensureExpressionPointerLevel(ssVar, ctx, arrowOrDot);

        if (isATemplateMethod) {
            return convertTemplateCall(ctx, prev, unqualifiedMethodName, arrowOrDot, maybeTmpl.get());
        } else if (isAMethod) {
            return convertMethodCall(ctx, prev, maybeMethod.get(), arrowOrDot);
        } else {
            assert isAField && ctx.LeftParen() != null;

            final Field field = maybeField.get();
            final Optional<SuperstructType> v = field.getSuperstructVariable();

            // has parens, so
            // field is a method (probably)
            return TypedExpression.maybeSuperstruct(
                    prev.expression() + getRestOfExpression(ctx),
                    v.flatMap(SuperstructType::call)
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
            final SuperstructType arraySSVariable,
            final ArrowOrDot arrowOrDot
    ) {
        final String indexExpression = dispatcher.visit(ctx.expression()).expression();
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
        final Optional<SuperstructType> optSSVar = ss
                .findMethod(ArraySuperstruct.INDEXER_METHOD_NAME)
                .flatMap(SuperstructMethod::returnType);
        return TypedExpression.maybeSuperstruct(
                finalExpression,
                optSSVar
        );
    }

    private TypedExpression convertTemplateCall(
            final SSCParser.PostfixExpressionContext ctx,
            final TypedExpression prev,
            final String methodName,
            final ArrowOrDot arrowOrDot,
            final TemplateMethod templateMethod
    ) {
        boolean isVisiting = false;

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
                    TemplateDispatchConvertor.getTypeArgumentsAsShorthands(dispatcher, typeArgsCtx.typeArgument())
            );

            isVisiting = !emittedMethodTemplates.contains(nameUnqualifiedTyped);
            if (isVisiting) {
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
                    ? ", " + dispatcher.visit(ctx.argumentExpressionList()).expression()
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
            final Optional<SuperstructType> returnType = SuperstructMethod.getSuperstructReturnType(
                    dispatcher, declSpecs, pointers
            );
            return TypedExpression.maybeSuperstruct(
                    String.format("%s(%s%s)", nameQualified, selfRef, args),
                    returnType
            );
        } finally {
            if (isVisiting)
                dispatcher.popReplacementsFrame();
        }
    }

    private TypedExpression convertMethodCall(
            final SSCParser.PostfixExpressionContext ctx,
            final TypedExpression prev,
            final SuperstructMethod method,
            final ArrowOrDot arrowOrDot
    ) {
        final String unqualifiedMethodName = method.name();
        assert prev.superstructVariable().isPresent();
        final SuperstructType ssVar = prev.superstructVariable().get();
        final SuperStruct ss = ssVar.getSuperstruct();
        final String qualifiedMethodName = ss.qualifyName(unqualifiedMethodName);

        final String selfRef = buildExpressionToPassToMethod(
                prev.expression(),
                method.metadata().isPassedByCopy(),
                arrowOrDot
        );

        final String args = ctx.argumentExpressionList() != null
                ? ", " + dispatcher.visit(ctx.argumentExpressionList()).expression() + " "
                : "";

        return TypedExpression.maybeSuperstruct(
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
            return TypedExpression.maybeSuperstruct(
                    dispatcher.visitSuper(ctx).expression(),
                    prev.superstructVariable()
            );
        }

        if (ctx.LeftParen() != null) {
            final Optional<SuperstructType> ssVar = prev
                    .superstructVariable()
                    .flatMap(SuperstructType::call);
            return TypedExpression.maybeSuperstruct(
                    prev.expression() + getRestOfExpression(ctx),
                    ssVar
            );
        }

        if (ctx.LeftBracket() == null)
            throw new AssertionError("Must be array access");

        final Optional<SuperstructType> ss = prev
                .superstructVariable()
                .map(SuperstructType::dereference);
        return TypedExpression.maybeSuperstruct(
                prev.expression() + getRestOfExpression(ctx),
                ss
        );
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
            final String key = dispatcher.visit(ident).expression();

            final SSCParser.TypeArgumentContext typeArg = typeArgs.get(i);
            final String val = dispatcher.visit(typeArg).expression();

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
        final String funcDef = dispatcher.visit(next.functionDefinition()).expression();

        dispatcher.removeTerminalReplacement(methodNameIdentifier);

        dispatcher.externalDeclarations.before().add(funcDef);
    }

    private TypedExpression getFieldAccessOrThrowIfPrivate(
            final SSCParser.PostfixExpressionContext ctx,
            final SuperStruct superStruct,
            final String fieldName
    ) {
        final Optional<Field> mField = superStruct.findField(fieldName);
        if (mField.isEmpty()) {
            throw noSuchMemberException(ctx, fieldName, superStruct, false);
        }

        assert mField.isPresent();
        final Field field = mField.get();
        if (isIllegallyAccessingPrivateMember(field.isPrivate(), superStruct.name())) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access private field '" + fieldName + "' from outside the superstruct", ctx
            );
        }

        // TODO (just like in Primary)
        //  field may be ss
        return dispatcher.visitSuper(ctx);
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
                .map(TypedExpression::expression)
                .collect(Collectors.joining());
    }

    private void ensureExpressionPointerLevel(
            final SuperstructType ssVar,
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

    private SSCTranspilerException noSuchMemberException(
            final ParserRuleContext ctx,
            final String memberName,
            final SuperStruct ss,
            final boolean isCalled
    ) {
        final String hasNoMemberMsg = "Superstruct '" + ss.prettyName() + "' has no "
                                      + (isCalled ? "member" : "field")
                                      + " called \"" + memberName + "\"";

        final Optional<SSMember> closestMember = closestMember(memberName, ss);
        if (closestMember.isEmpty()) {
            return dispatcher.getSSCLanguageException(
                    hasNoMemberMsg,
                    ctx
            );
        }

        final String hasNoMemberDidYouMeanMsg =
                hasNoMemberMsg + "; did you mean \""
                + closestMember.get().name
                + (closestMember.get().isTemplate ? "<>" : "")
                + (closestMember.get().isMethod ? "()" : "")
                + "\"?";

        // is true for arrays
        if (closestMember.get().ctx == null) {
            return dispatcher.getSSCLanguageException(
                    hasNoMemberDidYouMeanMsg,
                    ctx
            );
        }

        return dispatcher.getSSCCallbackException(
                hasNoMemberDidYouMeanMsg,
                ctx,
                closestMember.get().ctx
        );
    }

    private static class SSMember {
        final String name;
        final ParseTree ctx;
        final boolean isMethod;
        final boolean isTemplate;

        SSMember(
                final String name,
                final ParseTree ctx,
                final boolean isMethod,
                final boolean isTemplate
        ) {
            this.name = name;
            this.ctx = ctx;
            this.isMethod = isMethod;
            this.isTemplate = isTemplate;
        }
    }

    private Optional<SSMember> closestMember(
            final String usedMemberName,
            final SuperStruct ss
    ) {
        final TreeMap<Double, List<SSMember>> heap = new TreeMap<>();

        for (final SuperstructMethod method : ss.methods()) {
            if (method.context() == null) {
                continue; // builtin
            }

            if (!(method.context() instanceof SSCParser.FunctionDefinitionContext fnDefCtx))
                throw new AssertionError();

            final double closeness = Util.getStringDistance(usedMemberName, method.name());
            putToMapIfApplicable(
                    new SSMember(
                            method.name(),
                            SSCCUtil.deepestDeclarator(fnDefCtx.simpleDeclaration().declarator()).directDeclarator().Identifier(),
                            true,
                            false
                    ),
                    heap,
                    closeness
            );
        }
        for (final Template tmpl : ss.templates()) {
            final double closeness = Util.getStringDistance(usedMemberName, tmpl.name());
            putToMapIfApplicable(
                    new SSMember(
                            tmpl.name(),
                            TemplateDispatchConvertor.templateContextToIdentifier(tmpl.contexts().getFirst()),
                            true,
                            true
                    ),
                    heap,
                    closeness
            );
        }
        for (final Field field : ss.fields()) {
            final double stringDistance = Util.getStringDistance(usedMemberName, field.getName());
            putToMapIfApplicable(
                    new SSMember(field.getName(), field.getContext(), false, false),
                    heap,
                    stringDistance
            );
        }

        final Map.Entry<Double, List<SSMember>> biggestEntry = heap.lastEntry();
        if (biggestEntry == null) {
            return Optional.empty();
        }

        final List<SSMember> ls = biggestEntry.getValue();
        if (ls.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(ls.getFirst());
    }

    private static void putToMapIfApplicable(
            final SSMember field,
            final TreeMap<Double, List<SSMember>> map,
            final double stringDistance
    ) {
        if (stringDistance < Util.SIMILARITY_THRESHOLD) {
            return;
        }

        final List<SSMember> ls;
        if (map.containsKey(stringDistance)) {
            ls = map.get(stringDistance);
        } else {
            ls = new ArrayList<>();
            map.put(stringDistance, ls);
        }

        ls.add(field);
    }
}
