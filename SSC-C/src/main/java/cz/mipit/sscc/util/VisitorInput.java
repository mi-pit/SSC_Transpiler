package cz.mipit.sscc.util;

import antlr.ssc.SSCLexer;
import antlr.ssc.SSCParser;
import antlr.ssc.SymbolTable;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.exceptions.SSCErrorListener;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.tree.ParseTree;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public record VisitorInput(
        CommonTokenStream tokens,
        ParseTree tree,
        File file,
        SymbolTable symbolTable
) {
    public static Either<List<SSCTranspilerException>, VisitorInput> fromFile(final File file)
            throws IOException {
        final SSCLexer lexer = new SSCLexer(CharStreams.fromString(Files.readString(file.toPath())));

        final List<SSCTranspilerException> errors = new ArrayList<>();

        final SSCErrorListener listener = new SSCErrorListener(file, errors);
        lexer.removeErrorListeners();
        lexer.addErrorListener(listener);

        final CommonTokenStream tokens = new CommonTokenStream(lexer);

        final SSCParser parser = new SSCParser(tokens);

        parser.removeErrorListeners();
        parser.addErrorListener(listener);

        final ParseTree root = parser.compilationUnit();

        if (!errors.isEmpty()) {
            return Either.left(errors);
        }

        // TODO: option
        //if (options.antlrDebug())
        //  SSCCUtil.ASTPrint(root, parser);

        return Either.right(
                new VisitorInput(tokens, root, file, parser.getSymbolTable())
        );
    }
}
