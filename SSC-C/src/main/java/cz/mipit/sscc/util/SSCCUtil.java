package cz.mipit.sscc.util;


import antlr.ssc.SSCParser;
import cz.mipit.sscc.args.Colors;
import cz.mipit.sscc.ssc.compiler.visitors.CompilerState;
import cz.mipit.sscc.ssc.compiler.visitors.Worker;
import cz.mipit.sscc.util.annotations.NotNull;
import cz.mipit.sscc.util.annotations.Nullable;
import cz.mipit.sscc.util.color.ConsoleColorFactory;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RuleContext;
import org.antlr.v4.runtime.misc.Interval;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;


/**
 * Collection of functions specifically for working with Contexts and Nodes.
 * <p>
 * These are stateless, for functions which require some context, see {@link Worker}
 * </p>
 */
public final class SSCCUtil {
    public static SSCParser.DeclaratorContext deepestDeclarator(
            SSCParser.DeclaratorContext declarator
    ) {
        // declarator: (pointer declarationSpecifiers?)* directDeclarator
        while (declarator.directDeclarator().declarator() != null) {
            declarator = declarator.directDeclarator().declarator();
        }
        return declarator;
    }

    public static boolean simpleDeclarationIsFunction(SSCParser.SimpleDeclarationContext simpleDecl) {
        return declaratorIsFunction(simpleDecl.declarator());
    }

    public static boolean declaratorIsFunction(SSCParser.DeclaratorContext declarator) {
        return !deepestDeclarator(declarator)
                .directDeclarator()
                .parameterTypeList()
                .isEmpty();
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
            return List.of();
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

    /**
     * Creates a guaranteed-unique identifier based on the supplied parameters.
     *
     * @return the identifier
     */
    public static String createUniqueName(
            final @NotNull String prefix,
            final @Nullable String suffix
    ) {
        Objects.requireNonNull(prefix);

        Util.verifyStringCanBeIdentifier(prefix).ifPresent(i -> {
            throw new IllegalArgumentException(
                    String.format("Invalid character '%c' (idx %d)", prefix.charAt(i), i)
            );
        });

        return String.format(
                "%s_id%d%s",
                prefix,
                IDS.getAndIncrement(),
                Optional.ofNullable(suffix)
                        .map("_"::concat)
                        .orElse("")
        );
    }

    /**
     * Creates a guaranteed-unique identifier based on the supplied parameters.
     *
     * @param prefix                  prefix
     * @param surroundingFunctionName suffix
     * @return the identifier
     */
    public static String createUniqueName(
            final String prefix,
            final Optional<CompilerState.FunctionName> surroundingFunctionName
    ) {
        return createUniqueName(
                prefix,
                surroundingFunctionName.map(CompilerState.FunctionName::canonical).orElse(null)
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
     * @param tree   root ({@link antlr.ssc.SSCParser.CompilationUnitContext})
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
            nodeName = "" + Colors.FORE_GREEN + '"' + node.getText() + '"' + ConsoleColorFactory.COLOR_DEFAULT;
        }

        System.out.println(indent + nodeName);

        for (int i = 0; i < node.getChildCount(); i++) {
            recursiveASTPrint(node.getChild(i), parser, indentation + 1);
        }
    }

    public static TerminalNode getIdentifierFromDeclarator(
            final SSCParser.DeclaratorContext declarator
    ) {
        return deepestDeclarator(declarator).directDeclarator().Identifier();
    }

    /**
     * return a string converted char-by-char according to this contract:
     * <table>
     *   <tr>
     *     <th>Condition</th>
     *     <th>Conversion</th>
     *   </tr>
     *   <tr>
     *     <td>char is c-identifier-part</td>
     *     <td>no conversion</td>
     *   </tr>
     *   <tr>
     *     <td>char is '*'</td>
     *     <td>'p'</td>
     *   </tr>
     *   <tr>
     *     <td>char is whitespace</td>
     *     <td>char is discarded</td>
     *   </tr>
     *   <tr>
     *     <td>any other char (invalid identifier part, not a pointer)</td>
     *     <td>'0'</td>
     *   </tr>
     * </table>
     *
     * @param type String representation of the type. Preferably should be only a single keyword (like `int` or `size_t`),
     *             but this function is made to accept any string
     */
    public static String convertTypeToIdentifierPart(
            final String type
    ) {
        final StringBuilder builder = new StringBuilder();

        final char[] charArray = type.toCharArray();
        for (int i = 0; i < charArray.length; i++) {
            final char ch = charArray[i];
            if (Util.charMayBePartOfCIdentifier(i, ch)) {
                builder.append(ch);
            } else if (ch == '*') {
                builder.append('p');
            } else if (!Character.isWhitespace(ch)) {
                // '0' is an invalid start of an identifier => must be coming from here
                builder.append('0');
            }
        }

        // Verify
        for (int i = 0; i < builder.length(); i++) {
            final char c = builder.charAt(i);

            if (Util.charMayBePartOfCIdentifier(i, c))
                continue;

            throw new IllegalStateException(
                    "Something went wrong while converting template type: \"" + type + "\". " +
                    "Convertor emitted an invalid c-identifier character '" + c + "'"
            );
        }

        return builder.toString();
    }

    public static SSCParser.ParameterTypeListContext getParameterTypeListFromSimpleDeclaration(
            SSCParser.SimpleDeclarationContext simpleDeclarationCtx
    ) {
        return getParameterTypeListFromDeclarator(simpleDeclarationCtx.declarator());
    }

    // pointer* directDeclarator
    //  (+ some attrs)
    public static SSCParser.ParameterTypeListContext getParameterTypeListFromDeclarator(
            final SSCParser.DeclaratorContext declarator
    ) {
        final SSCParser.DeclaratorContext deepestDeclarator = deepestDeclarator(declarator);
        return deepestDeclarator
                .directDeclarator()
                .parameterTypeList()
                .getFirst();
    }


    private SSCCUtil() {
    }
}
