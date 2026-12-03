package cz.mipit.sscc.ssc.compiler.visitors;

import antlr.ssc.SSCParser;
import antlr.ssc.SSCParserBaseVisitor;
import cz.mipit.sscc.Logger;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.ssc.exceptions.children.SSCCallbackException;
import cz.mipit.sscc.ssc.exceptions.children.SSCLanguageException;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.RuleNode;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Abstract class for low-level visitor stuff.
 * <p>
 * Other visitors should extend this one.
 * </p>
 */
public abstract class BaseConvertorVisitor extends SSCParserBaseVisitor<TypedExpression> {
    protected final CommonTokenStream tokens;
    protected final File currentFile;

    protected boolean hasErrors;

    protected BaseConvertorVisitor(CommonTokenStream tokens, File currentFile) {
        this.tokens = tokens;
        this.currentFile = currentFile;

        hasErrors = false;
    }

    public boolean hasNoErrors() {
        return !hasErrors;
    }

    protected void processTranspilerException(SSCTranspilerException e) {
        Main.logger.printException(e);
        hasErrors = true;
    }


    abstract public void debugPrintDump();

    /**
     * Default method for visiting nodes.
     * Any visitor extending this one must
     *
     * @param node non-null parse tree
     * @return string of converted ssc code
     */
    @Override
    abstract public TypedExpression visit(ParseTree node);


    /**
     * Visits the node, bypassing any overrides of {@link BaseConvertorVisitor#visit(ParseTree)}.
     * <p>
     * This method is final to ensure this is always the case
     * and is not meant to be used from outside because of it's slightly confusing semantics.
     * </p>
     *
     * @param node non-null parse tree
     * @return string of converted ssc code
     */
    protected final TypedExpression visitDefault(ParseTree node) {
        return super.visit(node);
    }


    @Override
    public TypedExpression visitTerminal(TerminalNode node) {
        if (node.getSymbol().getType() == Token.EOF) {
            return TypedExpression.empty();
        }

        return TypedExpression.nonSuperstruct(node.getText());
    }


    @Override
    final public TypedExpression visitChildren(RuleNode node) {
        if (node.getChildCount() == 1) {
            try {
                return visit(node.getChild(0));
            } catch (final SSCTranspilerException e) {
                processTranspilerException(e);
                return TypedExpression.empty();
            }
        }
        return TypedExpression.nonSuperstruct(visitChildrenSimple(node));
    }

    private String visitChildrenSimple(RuleNode node) {
        final int childCount = node.getChildCount();
        final List<String> childrenAsStrings = new ArrayList<>(childCount);
        for (int i = 0; i < childCount; i++) {
            final ParseTree child = node.getChild(i);

            final String childText;
            try {
                childText = visit(child).expression();
            } catch (final SSCTranspilerException e) {
                processTranspilerException(e);
                continue;
            }

            childrenAsStrings.add(childText);
        }

        return String.join(" ", childrenAsStrings);
    }


    /// Returns the literal input, including whitespace and SSC-only keywords. Only meant for debugging/exceptions
    public String getLiteral(final ParseTree node) {
        if (node instanceof TerminalNode t)
            return t.getText();
        if (node instanceof ParserRuleContext p)
            return SSCCUtil.getLiteral(p, tokens);

        return "";
    }

    public SSCTranspilerException getSSCLanguageException(String message, ParseTree node) {
        return new SSCLanguageException(message, node, tokens);
    }

    public SSCTranspilerException getSSCCallbackException(
            String message, ParseTree curr, ParseTree old
    ) {
        return new SSCCallbackException(message, List.of(curr, old), tokens);
    }

    public void warn(String message) {
        Logger.warn(
                "%s: %s", currentFile.fullName(), message
        );
    }

    public void warn(String message, List<ParseTree> ctxs) {
        Logger.warn(
                SSCTranspilerException.createMessage(
                        SSCTranspilerException.Type.Warning,
                        SSCTranspilerException.getErrorMessages(
                                message,
                                ctxs,
                                tokens,
                                SSCTranspilerException.Type.Warning
                        )
                )
        );
    }


    private static final String SHIFT_OPERATOR_STRING = ">>";

    // ('<<' | '>' '>')
    @Override
    final public TypedExpression visitShiftOperator(SSCParser.ShiftOperatorContext ctx) {
        if (ctx.Greater().isEmpty()) {
            return visitChildren(ctx);
        }

        final List<TerminalNode> rightShiftTokens = ctx.Greater();
        final String literal = getLiteral(ctx);

        if (rightShiftTokens.size() != 2 || !SHIFT_OPERATOR_STRING.equals(literal)) {
            throw getSSCLanguageException(
                    "Invalid operator: '" + literal + "'",
                    ctx
            );
        }

        return TypedExpression.nonSuperstruct(SHIFT_OPERATOR_STRING);
    }
}
