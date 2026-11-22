package cz.mipit.sscc.ssc.exceptions.children;

import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.ssc.exceptions.data.EnumeratedLine;
import cz.mipit.sscc.ssc.exceptions.data.ErrorContext;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.exception.InternalErrorException;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.Token;

import java.nio.file.Files;
import java.util.List;

/**
 * Computationally heavy -- reads whole file
 */
public class SSCLexerException extends SSCTranspilerException {
    public SSCLexerException(String msg, int line, int charPositionInLine, File file) {
        super(
                Type.Antlr_parser,
                "Lexer error: " + msg,
                createRawContext(line, file),
                createDummyToken(line, charPositionInLine)
        );
    }

    private static CommonToken createDummyToken(int line, int pos) {
        CommonToken token = new CommonToken(
                Token.INVALID_TYPE, "lexer_error"
        );
        token.setLine(line);
        token.setCharPositionInLine(pos);
        token.setStartIndex(pos);
        token.setStopIndex(pos);
        return token;
    }

    private static ErrorContext createRawContext(int line, File file) {
        String lineContent = "";
        List<String> lines = InternalErrorException.getOrWrap(() -> Files.readAllLines(file.toPath()));
        if (line - 1 < lines.size()) {
            lineContent = lines.get(line - 1);
        }
        List<EnumeratedLine> enumLines = List.of(new EnumeratedLine(line, lineContent));
        return new ErrorContext(enumLines, Either.left(file.fullName()));
    }
}
