package cz.mipit.sscc.args;

import cz.mipit.sscc.Logger;
import cz.mipit.sscc.file.DirectoryTreeParser;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.file.FileType;
import cz.mipit.sscc.util.ExitValue;
import cz.mipit.sscc.util.exception.UnreachableCodeException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static cz.mipit.sscc.Logger.warn;
import static cz.mipit.sscc.Main.logger;
import static cz.mipit.sscc.args.SSCCOptions.OPTION_HELP;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;

public final class ArgumentParser {
    private final SSCCOptions options;

    private static final String HELP_STRING = """
            Usage: %ssscc [options|files]%s
            Options: %s// output of options marked as "unstable" is not guaranteed to stay consistent%s
            """
            .formatted(
                    Colors.GREEN,
                    COLOR_DEFAULT,
                    Colors.GRAY,
                    COLOR_DEFAULT
            );

    private static void printHelpAndExit() {
        System.out.print(HELP_STRING);
        for (final Option<?> option : SSCCOptions.newWithDefaults()) {
            option.print();
        }
        System.exit(0);
    }

    public static SSCCOptions parse(String[] args) {
        if (args.length == 0) {
            printHelpAndExit();
        }
        final ArgumentParser argumentParser = new ArgumentParser();
        final SSCCOptions opts = argumentParser.parse_(args);

        opts.compileTarget().map(Path::of).ifPresent(path -> {
            if (Files.exists(path) && (opts.verbose() || opts.debug())) {
                warn("File chosen as output already exists");
            }
            if (Files.isDirectory(path)) {
                Logger.errExit(ExitValue.INVALID_ARGUMENTS, "'" + opts.compileTarget() + "' is a directory");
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
                    options.addFile(verifyInputFilePath(Path.of(arg)));
                    yield NextOperation.FilesOnly;
                }

                case CompileTarget -> {
                    if (options.compileTarget().isPresent()) {
                        Logger.errExit(ExitValue.INVALID_ARGUMENTS, "Compile target is already set");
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
                        Logger.errExit(ExitValue.IO_EXCEPTION, io.getMessage());
                        throw new UnreachableCodeException();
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
                        final Path path = Path.of(arg);
                        final File file = verifyInputFilePath(path);

                        options.addFile(file);
                        yield NextOperation.None;
                    }
                    if (OPTION_HELP.matches(arg)) {
                        printHelpAndExit();
                    }
                    if (arg.startsWith("--cc=")) {
                        final String sub = arg.substring("--cc=".length());
                        final String[] spl = sub.split(",");
                        options.addCCOption(List.of(spl));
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
                    Logger.errExit(ExitValue.INVALID_ARGUMENTS, "Unknown option: " + arg);
                    throw new UnreachableCodeException();
                }

                case OutputFile -> {
                    options.setFormatOutputFile(arg);
                    yield NextOperation.None;
                }
            };
        }

        if (nextOperation.requiresArgument()) {
            Logger.errExit(ExitValue.INVALID_ARGUMENTS, "Missing argument for option '" + nextOperation + "'");
        }

        return options;
    }

    private static File verifyInputFilePath(final Path path) {
        if (!Files.exists(path)) {
            Logger.errExit(ExitValue.INVALID_ARGUMENTS, "File '" + path + "' does not exist");
        }
        if (!Files.isRegularFile(path)) {
            Logger.errExit(ExitValue.INVALID_ARGUMENTS, "File '" + path + "' is not a regular file");
        }

        final File file = File.fromPath(path.toAbsolutePath());

        if (file.suffix() == null) {
            Logger.errExit(ExitValue.INVALID_ARGUMENTS, "Could not verify type of file '" + file.absolutePathString() + "'");
        }

        return file;
    }

    private ArgumentParser() {
        options = SSCCOptions.newWithDefaults();
    }
}
