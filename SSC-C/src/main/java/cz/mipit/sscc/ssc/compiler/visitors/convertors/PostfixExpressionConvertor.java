package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.Field;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.collection.Box;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;

public class PostfixExpressionConvertor extends AbstractConvertor<SSCParser.PostfixExpressionContext> {
    private final Set<String> emittedMethodTemplates = new HashSet<>();

    public PostfixExpressionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.PostfixExpressionContext.class);
    }

    @Override
    public String convert(SSCParser.PostfixExpressionContext ctx) {
        /* Compound literals for some reason count as postfix expressions */
        if (ctx.typeName() != null) {
            /* postfixExpression.typeName implies compound literal */
            // TODO: check private fields?
            return dispatcher.visitSuper(ctx);
        }

        final List<TerminalNode> nodes = ctx.children
                .stream()
                .filter(child ->
                        child instanceof TerminalNode arrowOrDotNode
                        && (arrowOrDotNode.getSymbol().getType() == SSCParser.Arrow
                            || arrowOrDotNode.getSymbol().getType() == SSCParser.Dot))
                .map(TerminalNode.class::cast)
                .toList();

        if (!nodes.isEmpty()) {
            return convertMethodCall(ctx, ArrowOrDot.fromCtx(nodes.getFirst()));
        }

        return dispatcher.visitSuper(ctx);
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
                        "Superstruct '" + ssName + "' has no method called '" + methodName + "'",
                        primaryExpression
                );
            }
            final SuperstructMethod method = mMethod.get();
            return getSuperstructVariableFromMethod(method, primaryExpression);
        }

        if (!primaryExpression.Identifier().isEmpty()) {
            final String varName = dispatcher.visit(
                    primaryExpression.Identifier().getFirst()
            );
            return dispatcher.state.getSuperstructVariable(varName);
        }

        if (primaryExpression.LeftParen() != null) {
            final String visited = dispatcher.visit(
                    primaryExpression.expression()
            );
            return dispatcher.state.getSuperstructVariable(visited);
        }

        return Optional.empty();
    }

    private Optional<SuperstructVariable> getSuperstructVariableFromMethod(
            SuperstructMethod method,
            SSCParser.PrimaryExpressionContext primaryExpression
    ) {
        return method
                .returnType()
                .map(var -> {
                    if (var.getPointers().isEmpty()) {
                        throw dispatcher.getSSCLanguageException(
                                // from clang: "cannot take the address of an rvalue of type 'struct …'"
                                "Cannot call method on (cannot take the address of) an rvalue returned from `"
                                + dispatcher.getLiteral(primaryExpression)
                                + "`; consider introducing a variable",
                                primaryExpression
                        );
                    }
                    return var;
                });
    }

    private enum ArrowOrDot {
        Arrow, Dot,
        ;

        private static ArrowOrDot fromCtx(TerminalNode node) {
            return switch (node.getSymbol().getType()) {
                case SSCParser.Arrow -> Arrow;
                case SSCParser.Dot -> Dot;
                default -> throw new IllegalStateException("Unknown ArrowOrDot: " + node.getSymbol().getType());
            };
        }
    }

    // postfixExpression
    //    : primaryExpression
    //   (
    //        '[' expression ']'
    //         | '(' argumentExpressionList? ')'                           /* function call */
    //         | ('.' | '->')  Identifier '(' argumentExpressionList? ')'  // SSC: Object method call
    //         | ('.' | '->')  Identifier                                  /* Attribute access (plain C) */
    //         | '++'
    //         | '--'
    //    )*
    private String convertMethodCall_rec(
            final SuperstructVariable ssVar,
            final String prevExpression,
            final List<ParseTree> children,
            final ParseTree ctx
    ) {
        Main.logger.printDebug("ssVar: " + ssVar + " for expr: " + prevExpression);
        if (children.isEmpty()
            || ssVar == null
            || !(children.get(0) instanceof TerminalNode t
                 && (t.getSymbol().getType() == SSCParser.Arrow
                     || t.getSymbol().getType() == SSCParser.Dot))) {
            return prevExpression + SSCCUtil.getRestOfChildren(dispatcher, children);
        }

        final ArrowOrDot arrowOrDot = ArrowOrDot.fromCtx(t);
        if (!(children.get(1) instanceof TerminalNode methodNameNode) || methodNameNode.getSymbol().getType() != SSCParser.Identifier)
            throw new AssertionError();

        ensureExpressionPointerLevel(ssVar, ctx, arrowOrDot);

        final String methodName = dispatcher.visit(methodNameNode);
        final SuperStruct ss = ssVar.superstruct();

        final Optional<SuperstructMethod> maybeMethod = ss.findMethod(methodName);
        checkMethodAvailability(ctx, maybeMethod.orElse(null), ss, methodName);

        final String qualifiedName = ss.qualifyName(methodName);

        final SuperstructVariable typeOfExpression = maybeMethod
                .flatMap(SuperstructMethod::returnType)
                .orElse(null);

        final Box<Integer> currentChildIndex = new Box<>(2);
        {
            final ParseTree nextChild = children.get(currentChildIndex.item++);
            assert nextChild instanceof TerminalNode lp && lp.getSymbol().getType() == SSCParser.LeftParen;
        }
        final String finalExpression = getFinalExpression(
                children, prevExpression, currentChildIndex, qualifiedName
        );

        return convertMethodCall_rec(
                typeOfExpression,
                finalExpression,
                children.subList(currentChildIndex.item, children.size()),
                ctx
        );
    }

    private String convertMethodCall(
            final SSCParser.PostfixExpressionContext ctx,
            final ArrowOrDot arrowOrDot
    ) {
        final Box<Integer> currentChildIndex = new Box<>(0);
        final Box<Integer> primaryExpressionStopIndex = new Box<>(0);
        assertions(
                ctx, currentChildIndex, primaryExpressionStopIndex
        );

        Main.logger.printDebug(() -> arrowOrDot + " in '" + dispatcher.getLiteral(ctx) + "'");

        final SSCParser.PrimaryExpressionContext primaryExprCtx = ctx.primaryExpression();
        if (primaryExprCtx.Identifier() == null
            && primaryExprCtx.templateDispatch() == null) {
            throw dispatcher.getSSCLanguageException(
                    "Invalid left-side operand of a " + arrowOrDot + " expression",
                    primaryExprCtx
            );
        }

        final Optional<SuperstructVariable> maybeSSVar = getSuperstructPrimaryExpression(ctx);
        if (maybeSSVar.isEmpty()) {
            Main.logger.printDebug(() -> "\tExpression \"" + dispatcher.getLiteral(ctx.primaryExpression())
                                         + "\" is not superstruct; vars (" + dispatcher.getCurrentFunctionName().pretty() + "): "
                                         + dispatcher.state.currentVariables());
            return dispatcher.visitSuper(ctx);
        }
        final SuperstructVariable ssVar = maybeSSVar.get();
        final SuperStruct superStruct = ssVar.superstruct();

        final ParseTree nextChild = ctx.children.get(currentChildIndex.item++);
        if (!(nextChild instanceof TerminalNode methodNameIdentifierNode) || methodNameIdentifierNode.getSymbol().getType() != SSCParser.Identifier) {
            throw dispatcher.getSSCLanguageException(
                    "Invalid right-side operand of a "
                    + arrowOrDot.name().toLowerCase()
                    + " expression: expected method name identifier, got '" + dispatcher.getLiteral(nextChild) + "'",
                    ctx
            );
        }
        final String methodName = dispatcher.visit(methodNameIdentifierNode);

        final boolean isAField = superStruct.hasField(methodName);

        final Optional<SuperstructMethod> maybeMethod = superStruct.findMethod(methodName);
        final boolean isAMethod = maybeMethod.isPresent();

        final Optional<Template> maybeTmpl = superStruct.findTemplateMethod(methodName);
        final boolean isATemplateMethod = maybeTmpl.isPresent();

        if (!isAField && !isAMethod && !isATemplateMethod) {
            throw dispatcher.getSSCLanguageException(
                    "Trying to access an undeclared superstruct member '" + methodName + "'", ctx
            );
        }

        if (isATemplateMethod) {
            return doTemplate(
                    ctx, arrowOrDot, maybeTmpl.get(), methodName,
                    superStruct, ssVar, primaryExpressionStopIndex,
                    currentChildIndex
            );
        }

        if (isAField && !isAMethod) {
            Main.logger.printDebug(() -> "\t\tSeems to be a field. No conversion");
            return getFieldAccessOrThrowIfPrivate(ctx, superStruct, methodName);
        }
        assert isAMethod; // could still be a field, but methods take priority

        checkMethodAvailability(ctx, maybeMethod.get(), superStruct, methodName);

        final String qualifiedName = superStruct.qualifyName(methodName);

        {
            if (ctx.children.size() <= currentChildIndex.item
                || !(ctx.children.get(currentChildIndex.item) instanceof TerminalNode t)
                || t.getSymbol().getType() != SSCParser.LeftParen
            ) {
                Main.logger.printDebug(() -> "\tNo parentheses");
                return getFieldAccessOrThrowIfPrivate(ctx, superStruct, methodName);
            }
        }
        ++currentChildIndex.item;

        ensureExpressionPointerLevel(ssVar, ctx.primaryExpression(), arrowOrDot);

        final StringBuilder selfRef = new StringBuilder();

        if (arrowOrDot == ArrowOrDot.Dot) {
            selfRef.append('&');
        }
        selfRef.append(
                Objects.requireNonNullElseGet(
                        ssVar.getIdentifier(),
                        () -> _getChildrenUntil(ctx.children, primaryExpressionStopIndex.item)
                )
        );

        final String finalExpression = getFinalExpression(
                ctx.children,
                selfRef.toString(),
                currentChildIndex,
                qualifiedName
        );

        Main.logger.printDebug(() -> "Final expression: " + finalExpression);

        final SuperstructVariable typeOfExpression = maybeMethod
                .flatMap(SuperstructMethod::returnType)
                .orElse(null);

        return convertMethodCall_rec(
                typeOfExpression,
                finalExpression,
                ctx.children.subList(currentChildIndex.item, ctx.children.size()),
                methodNameIdentifierNode
        );
    }

    private String doTemplate(SSCParser.PostfixExpressionContext ctx, ArrowOrDot arrowOrDot,
                              Template template, String methodName, SuperStruct superStruct,
                              SuperstructVariable ssVar, Box<Integer> primaryExpressionStopIndex,
                              Box<Integer> currentChildIndex) {
        try (final Template.Closeable c = template.open()) {
            if (!(ctx.children.get(currentChildIndex.item) instanceof SSCParser.TemplateDispatchTypeArgumentsContext typeArgsCtx))
                throw new AssertionError();
            currentChildIndex.item++;
            assert ctx.children.get(currentChildIndex.item) instanceof TerminalNode t
                   && t.getSymbol().getType() == SSCParser.LeftParen;
            currentChildIndex.item++;

            final String nameUnqualifiedMangled = TemplateDispatchConvertor.mangleFunctionName(methodName);
            final String nameUnqualifiedTyped = TemplateDispatchConvertor.typeSpecifyTemplateName(
                    nameUnqualifiedMangled,
                    typeArgsCtx.typeArgument()
                            .stream()
                            .map(o -> TemplateDispatchConvertor.convertTypeArgumentToShorthand(dispatcher, o))
                            .toList()
            );

            if (!emittedMethodTemplates.contains(nameUnqualifiedTyped)) {
                emittedMethodTemplates.add(nameUnqualifiedTyped);
                visitTemplate(
                        c.iterator().next(/* is a function definition, therefore there's only one */),
                        ctx.templateDispatchTypeArguments().getFirst(),
                        nameUnqualifiedTyped
                );
            }

            final StringBuilder selfRef = new StringBuilder();
            if (arrowOrDot == ArrowOrDot.Dot) {
                selfRef.append('&');
            }
            selfRef.append(
                    Objects.requireNonNullElseGet(
                            ssVar.getIdentifier(),
                            () -> _getChildrenUntil(ctx.children, primaryExpressionStopIndex.item)
                    )
            );

            final String nameQualified = superStruct.qualifyName(nameUnqualifiedTyped);

            return getFinalExpression(
                    ctx.children,
                    selfRef.toString(),
                    currentChildIndex,
                    nameQualified
            );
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
        dispatcher.popReplacementsFrame();

        dispatcher.addExternalDeclarationToEmitBefore(funcDef);
    }

    private String getFieldAccessOrThrowIfPrivate(SSCParser.PostfixExpressionContext ctx, SuperStruct superStruct, String methodName) {
        final Optional<Field> mField = superStruct.findField(methodName);
        assert mField.isPresent();
        final Field field = mField.get();
        if (isIllegallyAccessingPrivateMember(field.isPrivate(), superStruct.name())) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access private field '" + methodName + "' from outside the superstruct", ctx
            );
        }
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

    private String _getChildrenUntil(List<ParseTree> children, int stopIdx) {
        assert stopIdx >= 0 && stopIdx < children.size();

        final StringBuilder s = new StringBuilder();
        for (int i = 0; i <= stopIdx; ++i) {
            s.append(
                    dispatcher.visit(children.get(i))
            );
        }
        return s + "";
    }

    private String getFinalExpression(
            List<ParseTree> children,
            String selfRef,
            Box<Integer> currentChildIndex,
            String qualifiedName
    ) {
        final StringJoiner argsJoiner = new StringJoiner(", ");
        argsJoiner.add(selfRef);
        {
            final ParseTree nextChild = children.get(currentChildIndex.item);
            if (nextChild instanceof SSCParser.ArgumentExpressionListContext) {
                currentChildIndex.item++;
                argsJoiner.add(
                        dispatcher.visit(nextChild)
                );
            }
        }
        {
            final ParseTree nextChild = children.get(currentChildIndex.item++);
            assert nextChild instanceof TerminalNode rp && rp.getSymbol().getType() == SSCParser.RightParen;
        }

        return qualifiedName + "( " + argsJoiner + " )";
    }

    private static void assertions(
            SSCParser.PostfixExpressionContext ctx,
            Box<Integer> idx,
            Box<Integer> primaryExprIdx
    ) {
        if (ctx.typeName() != null)
            throw new AssertionError("type name must not be null");
        if (ctx.Arrow().isEmpty() && ctx.Dot().isEmpty())
            throw new AssertionError("there must be an arrow or a dot");

        if (ctx.children.isEmpty())
            throw new AssertionError("no children");
        if (!(ctx.children.get(idx.item++) instanceof SSCParser.PrimaryExpressionContext))
            throw new AssertionError("missing primary expression");

        for (; idx.item < ctx.children.size(); ++idx.item, ++primaryExprIdx.item) {
            if (ctx.children.get(idx.item) instanceof TerminalNode t
                && (t.getSymbol().getType() == SSCParser.Arrow || t.getSymbol().getType() == SSCParser.Dot)
            ) {
                ++idx.item;
                return; // ok
            }
        }

        throw new AssertionError("no arrow or dot");
    }

    private void checkMethodAvailability(
            final ParseTree ctx,
            final SuperstructMethod maybeMethod,
            final SuperStruct ss,
            final String methodName
    ) {
        if (maybeMethod != null) {
            final boolean isIllegal = isIllegallyAccessingPrivateMember(
                    maybeMethod.metadata().isPrivate(),
                    ss.name()
            );
            if (isIllegal) {
                throw dispatcher.getSSCLanguageException(
                        "Cannot access private method '" + methodName + "' from outside the superstruct", ctx
                );
            }
            return;
        }

        Main.logger.printDebug(() -> "\tVariable does not have such a method");

        // Assume method will exist later
        if (isIllegallyAccessingPrivateMember(true, ss.name())) {
            throw dispatcher.getSSCLanguageException(
                    "Superstruct '" + ss.name() + "' has no method called '" + methodName + "'",
                    ctx
            );
        }

        // TODO: save and check all the end of superstruct definition
        Main.logger.printDebug(() ->
                "Did not find method `" + methodName + "`. " +
                "Converting anyway and hoping it gets defined later"
        );
    }

    private void ensureExpressionPointerLevel(SuperstructVariable ssVar, ParseTree ctx, ArrowOrDot arrowOrDot) {
        final int ptrLvl = ssVar.getPointers().size();

        if (arrowOrDot == ArrowOrDot.Dot && ptrLvl != 0) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot access non-local superstruct variable using '.'",
                    ctx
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
