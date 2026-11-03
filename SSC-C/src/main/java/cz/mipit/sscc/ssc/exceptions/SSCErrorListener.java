package cz.mipit.sscc.ssc.exceptions;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.exceptions.children.AntlrException;
import cz.mipit.sscc.ssc.exceptions.children.SSCLexerException;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;

import java.util.SequencedCollection;

public class SSCErrorListener extends BaseErrorListener {
    private final SequencedCollection<SSCTranspilerException> errors;
    private final File file;

    public SSCErrorListener(
            final File file,
            final SequencedCollection<SSCTranspilerException> errors
    ) {
        super();
        this.file = file;
        this.errors = errors;
    }

    @Override
    public void syntaxError(Recognizer<?, ?> recognizer,
                            Object offendingSymbol,
                            int line,
                            int charPositionInLine,
                            String msg,
                            RecognitionException e) {
        if (!(recognizer instanceof SSCParser parser)) {
            errors.add(
                    new SSCLexerException(
                            msg,
                            line,
                            charPositionInLine,
                            file
                    )
            );
            return;
        }

        final Token token = (Token) offendingSymbol;
        final CommonTokenStream stream = (CommonTokenStream) parser.getInputStream();

        final String symbolicNameMsg = msg.contains("expected")
                ? System.lineSeparator() + "    got " + SSCParser.VOCABULARY.getSymbolicName(token.getType())
                : "";

        errors.add(
                new AntlrException(
                        msg + symbolicNameMsg,
                        token,
                        stream
                )
        );
    }
}
