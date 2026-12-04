package cz.mipit.sscc.util;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.tmpl.ReplacementsFrame;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.CompilerState;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.color.ConsoleColor;
import cz.mipit.sscc.util.color.ConsoleColorFactory;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RuleContext;
import org.antlr.v4.runtime.misc.Interval;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.StringJoiner;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;

import static cz.mipit.sscc.util.SSCCUtil.Maths.digitsOf;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;

public final class SSCCUtil {
    private static final ConsoleColor COLOR_GREEN = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.GREEN
    );


    public static boolean simpleDeclarationIsFunction(SSCParser.SimpleDeclarationContext simpleDecl) {
        return declaratorIsFunction(simpleDecl.declarator());
    }

    public static boolean declaratorIsFunction(SSCParser.DeclaratorContext declarator) {
        return !declarator.directDeclarator().parameterTypeList().isEmpty();
    }


    public static boolean declarationSpecifiersContainStorageClass(
            final List<SSCParser.DeclarationSpecifierContext> declSpecs,
            final Function<SSCParser.StorageClassSpecifierContext, TerminalNode> declSpecGetter
    ) {
        return declSpecs
                .stream()
                .map(SSCParser.DeclarationSpecifierContext::storageClassSpecifier)
                .filter(Objects::nonNull)
                .map(declSpecGetter)
                .anyMatch(Objects::nonNull);
    }

    public static boolean declarationSpecifiersContainSSMemberSpec(
            final List<SSCParser.DeclarationSpecifierContext> declSpecs,
            final Function<SSCParser.SuperstructMemberDeclarationSpecifierContext, TerminalNode> declSpecGetter
    ) {
        return declSpecs
                .stream()
                .map(SSCParser.DeclarationSpecifierContext::superstructMemberDeclarationSpecifier)
                .filter(Objects::nonNull)
                .map(declSpecGetter)
                .anyMatch(Objects::nonNull);
    }


    public static TerminalNode getIdentifierFromDeclarator(SSCParser.DeclaratorContext declarator) {
        // declarator: (pointer declarationSpecifiers?)* directDeclarator
        while (declarator.directDeclarator().declarator() != null) {
            declarator = declarator.directDeclarator().declarator();
        }

        return declarator.directDeclarator().Identifier();
    }

    public static List<ParseTree> allMatchingChildren(ParseTree node, Predicate<ParseTree> matcher) {
        if (node == null) {
            return Collections.emptyList();
        }

        if (matcher.test(node)) {
            return List.of(node);
        }

        if (node instanceof TerminalNode) {
            return List.of();
        }

        final List<ParseTree> result = new ArrayList<>();
        for (int i = 0; i < node.getChildCount(); i++) {
            result.addAll(
                    allMatchingChildren(node.getChild(i), matcher)
            );
        }
        return result;
    }


    // declarator: (pointer declarationSpecifiers?)* directDeclarator
    public static String getDeclaratorForLambdaPassover(
            final VisitorDispatcher dispatcher,
            final SSCParser.DeclaratorContext declarator,
            final String newIdentifier,
            final boolean removeConstFromRightmostPointer
    ) {
        final StringJoiner joiner = new StringJoiner(" ");

        final SSCParser.PointerContext rightmostPointer = !removeConstFromRightmostPointer || declarator.pointer().isEmpty()
                ? null
                : declarator.pointer().getLast();

        for (final ParseTree child : declarator.children) {
            if (child instanceof SSCParser.DirectDeclaratorContext directDeclarator) {
                final String got = renameDeclarator(
                        dispatcher,
                        getIdentifierFromDeclarator(declarator),
                        directDeclarator,
                        newIdentifier
                );
                joiner.add(got);
                break;
            }

            if (child == rightmostPointer) {
                assert child != null;
                joiner.add(
                        removeConstFromPointer(dispatcher, rightmostPointer)
                );
                continue;
            }
            joiner.add(dispatcher.visit(child).expression());
        }

        return joiner.toString();
    }


    private static String removeConstFromPointer(
            final VisitorDispatcher dispatcher,
            final SSCParser.PointerContext rightmostPointer
    ) {
        final StringJoiner pointerJoiner = new StringJoiner(" ");
        // (('*' | '^') typeQualifierList?)+
        for (final ParseTree pointerChild : rightmostPointer.children) {
            if (!(pointerChild instanceof SSCParser.TypeQualifierListContext typeQualifiers)) {
                pointerJoiner.add(
                        dispatcher.visit(pointerChild).expression()
                );
                continue;
            }

            for (final SSCParser.TypeQualifierContext typeQualifierContext : typeQualifiers.typeQualifier()) {
                if (typeQualifierContext.Const() != null) {
                    continue;
                }

                pointerJoiner.add(
                        dispatcher.visit(typeQualifierContext).expression()
                );
            }
        }
        return pointerJoiner.toString();
    }

    //	  Identifier attributeSpecifierSequence?
    //	| '(' declarator ')'
    //	| Identifier ':' DigitSequence         // bit field
    //	| vcSpecificModifer Identifier         // Visual C Extension
    //	| '(' vcSpecificModifer declarator ')' // Visual C Extension
    //	| gnuAttribute
    //    )
    //    ( '[' typeQualifierList? assignmentExpression? ']' attributeSpecifierSequence?
    //      | '[' 'static' typeQualifierList? assignmentExpression ']' attributeSpecifierSequence?
    //      | '[' typeQualifierList 'static' assignmentExpression ']' attributeSpecifierSequence?
    //      | '[' typeQualifierList? '*' ']' attributeSpecifierSequence?
    //      | '(' parameterTypeList ')' attributeSpecifierSequence?
    //    )*
    public static String renameDeclarator(
            final VisitorDispatcher dispatcher,
            final TerminalNode identifierNode,
            final SSCParser.DirectDeclaratorContext directDeclarator,
            final String newIdentifier
    ) {
        final boolean hasAnyBrackets = !directDeclarator.LeftBracket().isEmpty();
        if (hasAnyBrackets) {
            dispatcher.addTerminalReplacement(identifierNode, String.format("( * %s )", newIdentifier));
        } else {
            dispatcher.addTerminalReplacement(identifierNode, newIdentifier);
        }

        final StringJoiner s = new StringJoiner(" ");
        {
            boolean hasFoundBrackets = false;
            boolean currentlyInFirstBrackets = false;
            for (final ParseTree child : directDeclarator.children) {
                if (child instanceof TerminalNode t) {
                    if (t.getSymbol().getType() == SSCParser.LeftBracket && !hasFoundBrackets) {
                        hasFoundBrackets = true;
                        currentlyInFirstBrackets = true;
                    }

                    if (currentlyInFirstBrackets && t.getSymbol().getType() == SSCParser.RightBracket) {
                        currentlyInFirstBrackets = false;
                        continue;
                    }
                }

                if (currentlyInFirstBrackets) {
                    continue;
                }

                s.add(
                        dispatcher.visit(child).expression()
                );
            }
        }

        dispatcher.removeTerminalReplacement(identifierNode);

        return s.toString();
    }


    // vcSpecificModifer? pointer
    // vcSpecificModifer? pointer? directAbstractDeclarator gccDeclaratorExtension*
    public static String insertIdentifierIntoDeclarator(
            VisitorDispatcher dispatcher,
            SSCParser.AbstractDeclaratorContext ctx,
            String identifier
    ) {
        if (ctx == null) {
            return identifier;
        }

        // vcSpecificModifer? pointer
        if (ctx.directAbstractDeclarator() == null) {
            return dispatcher.visit(ctx).expression() + " " + identifier;
        }

        final String vcSpecMod = ctx.vcSpecificModifer() != null
                ? dispatcher.visit(ctx.vcSpecificModifer()).expression() + " "
                : "";
        final String pointer = ctx.pointer() != null
                ? dispatcher.visit(ctx.pointer()).expression() + " "
                : "";

        return vcSpecMod + pointer + insertIdentifierIntoDeclarator(
                dispatcher,
                ctx.directAbstractDeclarator(),
                identifier
        );
    }

    // '(' abstractDeclarator ')' gccDeclaratorExtension*
    // '[' typeQualifierList? assignmentExpression? ']'
    // '[' 'static' typeQualifierList? assignmentExpression ']'
    // '[' typeQualifierList 'static' assignmentExpression ']'
    // '[' '*' ']'
    // '(' parameterTypeList ')' gccDeclaratorExtension*
    // directAbstractDeclarator '[' typeQualifierList? assignmentExpression? ']'
    // directAbstractDeclarator '[' 'static' typeQualifierList? assignmentExpression ']'
    // directAbstractDeclarator '[' typeQualifierList 'static' assignmentExpression ']'
    // directAbstractDeclarator '[' '*' ']'
    // directAbstractDeclarator '(' parameterTypeList ')' gccDeclaratorExtension*
    public static String insertIdentifierIntoDeclarator(
            VisitorDispatcher dispatcher,
            SSCParser.DirectAbstractDeclaratorContext ctx,
            String identifier
    ) {
        if (ctx.abstractDeclarator() != null) {
            return String.format(
                    "( %s ) %s",
                    insertIdentifierIntoDeclarator(dispatcher, ctx.abstractDeclarator(), identifier),
                    getRestOfChildren(dispatcher, ctx, 3)
            );
        }

        if (ctx.directAbstractDeclarator() != null) {
            final String dirAbsDecl = insertIdentifierIntoDeclarator(
                    dispatcher,
                    ctx.directAbstractDeclarator(),
                    identifier
            );
            return dirAbsDecl + getRestOfChildren(dispatcher, ctx, 1);
        }

        return identifier + " " + getRestOfChildren(dispatcher, ctx, 0);
    }


    public static String getRestOfChildren(
            final VisitorDispatcher dispatcher,
            final ParseTree node,
            final int offset
    ) {
        final StringJoiner buf = new StringJoiner(" ");
        for (int i = offset; i < node.getChildCount(); i++) {
            final ParseTree child = node.getChild(i);
            buf.add(dispatcher.visit(child).expression());
        }
        return buf.toString();
    }

    public static String getRestOfChildren(
            final VisitorDispatcher dispatcher,
            final List<ParseTree> children
    ) {
        final StringJoiner buf = new StringJoiner(" ");
        for (final ParseTree child : children) {
            buf.add(dispatcher.visit(child).expression());
        }
        return buf.toString();
    }


    private static final AtomicLong IDS = new AtomicLong();


    public static String createNameWithID(
            final String sscIdentifier
    ) {
        return createNameWithID(sscIdentifier, (String) null);
    }

    public static String createNameWithID(
            final String sscIdentifier,
            final String surroundingFunctionName
    ) {
        Text.verifyStringCanBeIdentifier(sscIdentifier).ifPresent(i -> {
            throw new IllegalArgumentException(
                    String.format("Invalid character '%c' (idx %d)", sscIdentifier.charAt(i), i)
            );
        });
        return String.format(
                "%s_id%d%s",
                sscIdentifier,
                IDS.getAndIncrement(),
                Optional
                        .ofNullable(surroundingFunctionName)
                        .map(str -> "_" + str)
                        .orElse("")
        );
    }

    public static String createNameWithID(
            final String sscIdentifier,
            final CompilerState.FunctionName surroundingFunctionName
    ) {
        return createNameWithID(
                sscIdentifier,
                surroundingFunctionName == null ? null : surroundingFunctionName.canonical()
        );
    }


    // specifierQualifierList abstractDeclarator?
    public static String createTypedef(
            final VisitorDispatcher dispatcher,
            final String prefix,
            final String surroundingFunctionName,
            final SSCParser.TypeNameContext typeName
    ) {
        // typeSpecifierQualifier+
        if (typeNameIsVoid(dispatcher, typeName)) {
            return "void";
        }

        final List<ParseTree> identifier = allMatchingChildren(
                typeName.abstractDeclarator(),
                node -> node instanceof TerminalNode t && t.getSymbol().getType() == SSCParser.Identifier
        );
        identifier.forEach(node -> {
            throw dispatcher.getSSCLanguageException(
                    "Identifiers not allowed in lambda return types", node
            );
        });

        final String typedefIdentifier = createNameWithID(prefix, surroundingFunctionName);
        final String typedefDeclarator = insertIdentifierIntoDeclarator(
                dispatcher,
                typeName.abstractDeclarator(),
                typedefIdentifier
        );
        final String typedefSpecifiersQualifiers = dispatcher.visit(typeName.specifierQualifierList()).expression();
        final String typedef = "typedef " + typedefSpecifiersQualifiers + " " + typedefDeclarator + ";";
        dispatcher.externalDeclarations.before().add(typedef);
        return typedefIdentifier;
    }

    public static boolean typeNameIsVoid(VisitorDispatcher dispatcher, SSCParser.TypeNameContext typeName) {
        final String literal = dispatcher.getLiteral(typeName);
        return "void".equals(literal);
    }

    /**
     * Returns the exact text corresponding to a ParserRuleContext.
     * Works for any context.
     */
    public static String getLiteral(ParserRuleContext ctx, CommonTokenStream tokens) {
        final int start = ctx.getStart().getTokenIndex();
        final int stop = ctx.getStop().getTokenIndex();
        return tokens.getText(Interval.of(start, stop));
    }

    /**
     * For debugging
     *
     * @param tree   root
     * @param parser parser
     */
    public static void ASTPrint(ParseTree tree, Parser parser) {
        recursiveASTPrint(tree, parser, 0);
    }

    private static void recursiveASTPrint(ParseTree node, Parser parser, int indentation) {
        final String indent = "  ".repeat(indentation);

        final String nodeName;
        if (node instanceof RuleContext ctx) {
            final int ruleIndex = ctx.getRuleIndex();
            nodeName = parser.getRuleNames()[ruleIndex];
        } else {
            assert node instanceof TerminalNode;
            nodeName = "" + COLOR_GREEN + '"' + node.getText() + '"' + COLOR_DEFAULT;
        }

        System.out.println(indent + nodeName);

        for (int i = 0; i < node.getChildCount(); i++) {
            recursiveASTPrint(node.getChild(i), parser, indentation + 1);
        }
    }

    public static Optional<String> superstructNameFromTypeSpecifier(
            final VisitorDispatcher dispatcher,
            final SSCParser.TypeSpecifierContext type
    ) {
        if (type.templateDispatch() != null) {
            return Optional.of(dispatcher.visit(type.templateDispatch()).expression());
        }
        if (type.superStructSpecifier() != null) {
            return Optional.of(dispatcher.visit(type.superStructSpecifier().Identifier()).expression());
        }
        if (type.typedefName() != null) {
            final String typedefNameString = dispatcher.visit(type.typedefName()).expression();
            return dispatcher.state
                    .getSuperstructTypedef(typedefNameString)
                    .map(Typedef::getRepresentedType)
                    .map(SuperStruct::name);
        }

        return Optional.empty();
    }

    public static Optional<SuperStruct> superstructFromTypeName(
            final VisitorDispatcher dispatcher,
            final SSCParser.TypeNameContext typeNameCtx
    ) {
        final SSCParser.SpecifierQualifierListContext specListCtx = typeNameCtx.specifierQualifierList();
        assert specListCtx != null;

        final List<SSCParser.TypeSpecifierQualifierContext> typeSpecifierQualifierList =
                specListCtx.typeSpecifierQualifier();

        for (final SSCParser.TypeSpecifierQualifierContext ctx : typeSpecifierQualifierList) {
            if (ctx.alignmentSpecifier() != null || ctx.typeQualifier() != null) {
                continue;
            }
            //    | superStructSpecifier            // SSC: superstruct as type specifier
            //    | Superstruct? templateDispatch   // SSC: superstruct template as type specifier
            final SSCParser.TypeSpecifierContext typeSpecCtx = ctx.typeSpecifier();
            assert typeSpecCtx != null;

            final Optional<String> optSSName = superstructNameFromTypeSpecifier(dispatcher, typeSpecCtx);
            if (optSSName.isPresent()) {
                return optSSName.flatMap(dispatcher.state::getSuperstruct);
            }
        }

        return Optional.empty();
    }

    public static Optional<Either<String, Typedef<SuperStruct>>> findSuperstructNameInDeclarationSpecifiers(
            final VisitorDispatcher dispatcher,
            final List<SSCParser.DeclarationSpecifierContext> declSpecs
    ) {
        for (final SSCParser.DeclarationSpecifierContext declSpec : declSpecs) {
            if (declSpec.typeSpecifier() == null) {
                continue;
            }

            final SSCParser.TypeSpecifierContext typeSpec = declSpec.typeSpecifier();
            if (typeSpec.superStructSpecifier() != null) {
                final String ssName = dispatcher.visit(typeSpec.superStructSpecifier().Identifier()).expression();
                return Optional.of(Either.left(ssName));
            }

            if (typeSpec.templateDispatch() != null) {
                final String ssName = dispatcher.visit(typeSpec.templateDispatch()).expression();
                return Optional.of(Either.left(ssName));
            }

            final Optional<Typedef<SuperStruct>> typedef = dispatcher.state.getSuperstructTypedef(
                    dispatcher.visit(typeSpec).expression()
            );
            return typedef.map(Either::right);
        }

        return Optional.empty();
    }

    public static String getPrettyName(VisitorDispatcher dispatcher, TerminalNode identifier) {
        final String literal = dispatcher.getLiteral(identifier);
        final StringBuilder builder = new StringBuilder(literal);
        if (dispatcher.state.isInATemplate()) {
            for (final ReplacementsFrame replacementFrame : dispatcher.getReplacementsStack()) {
                final StringJoiner tmplJoiner = new StringJoiner(", ", "<", ">");
                for (final Map.Entry<String, String> repl : replacementFrame) {
                    tmplJoiner.add(repl.getKey() + "->" + repl.getValue());
                }
                builder.append(tmplJoiner);
            }
        }
        return builder.toString();
    }

    public static Optional<SuperstructType> getSSVariableFromTypeName(
            final VisitorDispatcher dispatcher,
            final SSCParser.TypeNameContext typeNameCtx
    ) {
        final Optional<SuperStruct> optSSReturnType = superstructFromTypeName(dispatcher, typeNameCtx);
        final Optional<SuperstructType> returnType = optSSReturnType
                .map(ss -> SuperstructType.variable(
                        ss,
                        Pointer.fromAbstractDeclarator(dispatcher, typeNameCtx.abstractDeclarator()),
                        null
                ));
        return returnType;
    }


    public static class Text {
        public static final String INDENT = "    ";

        /// returns index where the first invalid character is
        public static OptionalInt verifyStringCanBeIdentifier(String s) {
            if (s.isEmpty()) {
                return OptionalInt.of(0);
            }

            for (int c, i = 0; i < s.length(); i++) {
                c = s.codePointAt(i);
                if (!charMayBePartOfCIdentifier(i, c))
                    return OptionalInt.of(i);
            }
            return OptionalInt.empty();
        }

        public static boolean charMayBePartOfCIdentifier(int index, int c) {
            if (c > 0b0111_1111) {
                return false;
            }
            assert ((char) c) == c;
            return charMayBePartOfCIdentifier(index, (char) c);
        }

        public static boolean charMayBePartOfCIdentifier(int indexWithinIdentifier, char c) {
            return (c >= 'a' && c <= 'z') ||
                   (c >= 'A' && c <= 'Z') ||
                   (indexWithinIdentifier > 0 && (c >= '0' && c <= '9')) ||
                   (c == '_');
        }

        public static int getLineNumberLength(final int min, final int max) {
            return Math.max(1, Math.max(digitsOf(min), digitsOf(max)));
        }
    }

    public static class Maths {
        public static int digitsOf(int num) {
            int ndigs = 0;
            while (num > 0) {
                num /= 10;
                ++ndigs;
            }

            return ndigs;
        }

        public static boolean isPowerOfTwo(long l) {
            return (l & (l - 1)) == 0;
        }
    }


    private SSCCUtil() {
    }
}
