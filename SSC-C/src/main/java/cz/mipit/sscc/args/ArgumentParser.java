package cz.mipit.sscc.args;

import cz.mipit.sscc.Logger;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.file.DirectoryTreeParser;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.file.FileType;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.ssc.exceptions.data.EnumeratedLine;
import cz.mipit.sscc.ssc.exceptions.data.ErrorContext;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.Exit;
import cz.mipit.sscc.util.ExitValue;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.Token;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static cz.mipit.sscc.Main.logger;
import static cz.mipit.sscc.args.SSCCOptions.OPTION_HELP;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;

public final class ArgumentParser {
    private final SSCCOptions options;

    private static final String HELP_STRING =
            "Usage: " + Colors.FORE_GREEN + "sscc (option|file)*" + COLOR_DEFAULT + "\n" +
            "Options: " + Colors.FORE_GRAY + "// output of options marked as \"unstable\" is not guaranteed to stay consistent" + COLOR_DEFAULT + "\n";

    private static final List<Character> POSSIBLE_NONDIGIT_OPTIMIZATION_VALUES = List.of('s', 'z', 'g');

    private static void printHelpAndExit() {
        System.out.print(HELP_STRING);
        SSCCOptions.newWithDefaults().forEach(Option::print);
        throw Exit.withCode(0);
    }

    public static SSCCOptions parse(String[] args) {
        if (args.length == 0) {
            printHelpAndExit();
        }
        final ArgumentParser argumentParser = new ArgumentParser();
        final SSCCOptions opts = argumentParser.parse_(args);

        opts.compileTarget().map(Path::of).ifPresent(path -> {
            if (Files.notExists(path)) {
                return;
            }

            if (Files.isDirectory(path)) {
                throw invalidArgException("'" + path + "' is a directory", args, path.toString());
            }

            if (opts.verbose() || opts.debug()) {
                Logger.warn("File chosen as output already exists");
            }
        });

        return opts;
    }

    @SuppressWarnings("DuplicateExpressions") /* Path.of(arg) could throw if unverified */
    private SSCCOptions parse_(String[] args) {
        NextOperation nextOperation = NextOperation.None;
        FileType nextFileType = null;
        for (final String arg : args) {
            nextOperation = switch (nextOperation) {
                case FilesOnly -> {
                    options.addFile(
                            inputFilePathVerified(arg, args)
                    );
                    yield NextOperation.FilesOnly;
                }

                case CompileTarget -> {
                    if (options.compileTarget().isPresent()) {
                        throw invalidArgException("Compile target is already set", args, arg);
                    }
                    options.setCompileTarget(arg);
                    yield NextOperation.None;
                }

                case LibPath -> {
                    final Set<File> files;
                    try {
                        files = DirectoryTreeParser.getFilesInDirectory(Path.of(arg), Set.of("ssc", "c"));
                    } catch (final IOException io) {
                        logger.printException(io);
                        throw Exit.withCode(ExitValue.IO_EXCEPTION);
                    }
                    options.addFiles(files);
                    yield NextOperation.None;
                }

                case FileType -> {
                    nextFileType = FileType.fromString(arg);
                    yield NextOperation.InputFile;
                }

                case InputFile -> {
                    final Path path = Path.of(arg);
                    final File in = nextFileType == null
                            ? File.fromPath(path)
                            : File.fromPath(nextFileType, path);
                    nextFileType = null;

                    options.addFile(in);
                    yield NextOperation.None;
                }

                case None -> {
                    if (!arg.startsWith("-")) {
                        final File file = inputFilePathVerified(arg, args);

                        options.addFile(file);
                        yield NextOperation.None;
                    }
                    if (OPTION_HELP.matches(arg)) {
                        printHelpAndExit();
                    }
                    if (arg.startsWith(SSCCOptions.OPTSTR_NO_SEMANTICS)) {
                        /// this option is processed in {@link antlr.ssc.SSCParserBase}
                        yield NextOperation.None;
                    }
                    if (arg.startsWith("--cc")) {
                        if (arg.length() == 4 || arg.charAt(4) != '=') {
                            throw invalidArgException("Expected '='", args, arg);
                        }
                        final String sub = arg.substring("--cc=".length());
                        final String[] spl = sub.split(",");
                        options.addCCOption(List.of(spl));
                        yield NextOperation.None;
                    }
                    if (arg.startsWith("-D")) {
                        if ("-D".equals(arg)) {
                            throw invalidArgException("No macro to define", args, arg);
                        }
                        options.addPreprocessorDefinition(arg.trim());
                        yield NextOperation.None;
                    }
                    if (arg.startsWith("-O")) {
                        final String sliced = arg.substring(2);
                        if (sliced.isEmpty()) {
                            throw invalidArgException("Optimization level required", args, arg);
                        }
                        if (sliced.length() != 1) {
                            throw invalidArgException("Too many characters for optimization option", args, arg);
                        }
                        final char asChar = sliced.charAt(0);
                        if (!Character.isDigit(asChar) && !POSSIBLE_NONDIGIT_OPTIMIZATION_VALUES.contains(asChar)) {
                            throw invalidArgException(
                                    "Invalid optimization level; expected digit or one of " + POSSIBLE_NONDIGIT_OPTIMIZATION_VALUES,
                                    args, arg
                            );
                        }
                        options.setOptimizationLevel(asChar);
                        yield NextOperation.None;
                    }

                    for (final Option<?> opt : options) {
                        if (opt.matches(arg)) {
                            if (opt.defaultValue() instanceof Boolean def) {
                                opt.setValue(!def);
                            }

                            yield opt.nextOperation();
                        }
                    }

                    throw invalidArgException("Unknown option", args, arg);
                }

                case OutputFile -> {
                    options.setFormatOutputFile(arg);
                    yield NextOperation.None;
                }
            };
        }

        if (nextOperation.requiresArgument()) {
            throw invalidArgException("Missing argument for '" + nextOperation + "'", args, args[args.length - 1]);
        }

        return options;
    }


    private static CommonToken createDummyToken(int start, int stop) {
        final CommonToken token = new CommonToken(
                Token.INVALID_TYPE, "lexer_error"
        );
        token.setCharPositionInLine(start);
        token.setStartIndex(start);
        token.setStopIndex(stop);
        return token;
    }

    private static SSCTranspilerException invalidArgException(
            final String message,
            final String[] args,
            final String offendingArg
    ) {
        int start = 0;
        for (final String arg : args) {
            if (arg.equals(offendingArg)) {
                break;
            }
            start += arg.length() + 1; // +1 for space
        }

        return new SSCTranspilerException(
                SSCTranspilerException.Type.Command_line,
                "Invalid command line argument '" + offendingArg + "': " + message,
                errorContextFromArgs(args),
                createDummyToken(start, start + offendingArg.length() - 1)
        );
    }

    private static ErrorContext errorContextFromArgs(String[] args) {
        return new ErrorContext(
                List.of(
                        new EnumeratedLine(-1, Main.SSCC_NAME + " " + String.join(" ", args))
                ),
                Either.right("<command line arguments>")
        );
    }

    private static File inputFilePathVerified(
            final String arg,
            final String[] args
    ) {
        final Path path;
        try {
            path = Path.of(arg);
        } catch (InvalidPathException e) {
            throw invalidArgException("Invalid path: \"" + e.getMessage() + "\"", args, arg);
        }

        if (!Files.exists(path)) {
            throw invalidArgException("File does not exist", args, arg);
        }
        if (!Files.isRegularFile(path)) {
            throw invalidArgException("File is not a regular file", args, arg);
        }

        final File file = File.fromPath(path);

        if (file.suffix() == null) {
            throw invalidArgException("Could not verify type of file", args, arg);
        }

        return file;
    }

    private ArgumentParser() {
        options = SSCCOptions.newWithDefaults();
    }
}
