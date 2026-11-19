package cz.mipit.sscc.ssc.exceptions.children;

import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

public class SSCLanguageException extends SSCTranspilerException {
    public SSCLanguageException(
            String message,
            ParseTree ctx,
            CommonTokenStream tokens
    ) {
        super(Type.Language, message, ctx, tokens);
    }
}
