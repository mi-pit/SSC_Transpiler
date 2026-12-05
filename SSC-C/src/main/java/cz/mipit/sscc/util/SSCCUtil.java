package cz.mipit.sscc.util;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.CompilerState;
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
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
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


    public static boolean typeNameIsVoid(SSCParser.TypeNameContext typeName) {
        return "void".equals(typeName.getText());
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

    public static TerminalNode getIdentifierFromDeclarator(SSCParser.DeclaratorContext declarator) {
        // declarator: (pointer declarationSpecifiers?)* directDeclarator
        while (declarator.directDeclarator().declarator() != null) {
            declarator = declarator.directDeclarator().declarator();
        }

        return declarator.directDeclarator().Identifier();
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
