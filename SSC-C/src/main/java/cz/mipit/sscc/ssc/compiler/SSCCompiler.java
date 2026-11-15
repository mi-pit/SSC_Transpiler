package cz.mipit.sscc.ssc.compiler;

import cz.mipit.sscc.Logger;
import cz.mipit.sscc.args.SSCCOptions;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.file.FileType;
import cz.mipit.sscc.ssc.compiler.visitors.BaseConvertorVisitor;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.compiler.visitors.fmt.FormattingConvertor;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.ExitValue;
import cz.mipit.sscc.util.VisitorInput;
import cz.mipit.sscc.util.collection.builder.ListBuilder;
import cz.mipit.sscc.util.exception.InternalErrorException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static cz.mipit.sscc.Logger.errReturn;
import static cz.mipit.sscc.Main.logger;

public final class SSCCompiler {
    private static final String SSC_DEF_MACRO_STRING_NAME = "__SSC_SOURCE__";
    private static final String SSC_DEF_MACRO_STRING_VALUE = "202609L";

    public static final Path SSCLIB_HOME;

    static {
        final String sscLibHomeEnv = System.getenv("SSCLIB_HOME");
        if (sscLibHomeEnv == null) {
            Logger.errExit(ExitValue.LIBRARY_NOT_FOUND, "SSCLIB_HOME not set");
        }

        assert sscLibHomeEnv != null;
        final Path asPath = Path.of(sscLibHomeEnv);

        if (!Files.exists(asPath)) {
            Logger.errExit(ExitValue.LIBRARY_NOT_FOUND, "file doesn't exist: " + sscLibHomeEnv);
        }

        if (!Files.isDirectory(asPath)) {
            Logger.errExit(ExitValue.LIBRARY_NOT_FOUND, "not a directory: " + sscLibHomeEnv);
        }

        assert asPath != null;
        SSCLIB_HOME = asPath.toAbsolutePath();
    }

    private final SSCCOptions options;

    private static final List<String> CC_OPTIONS = List.of(
            "-Wall",
            "-Wextra",

            "-Wno-unused-function",

            /* Things like `object Template<void *> var = {};`
             * turns into
             * struct ‹Template__void*›; // <- semicolon inserted; needed
             * struct ‹Template__void*› var = {};
             *
             * while `object NotATemplate { ... };`
             * turns into
             * struct NotATemplate { ... };; // <- semicolon inserted; extraneous
             */
            "-Wno-extra-semi",

            "-Werror"
    );

    private final List<String> ccProcessArgBase;

    public SSCCompiler(final SSCCOptions options) {
        this.options = options;

        ccProcessArgBase = ListBuilder
                .with("cc")
                .plus("-I" + SSCLIB_HOME + "/include/")
                .plusMany(CC_OPTIONS)
                .plus("--std=c2x")
                .plusMany(options.getCCOptions()) // from argv
                .build();
    }

    private static Stream<File> getSimpleFileStream(Set<File> files) {
        return files.stream();
    }

    private static Stream<File> getParallelFileStream(Set<File> files) {
        return files.parallelStream();
    }

    public ExitValue run() {
        if (options.filesToProcess().isEmpty()) {
            return errReturn(ExitValue.INVALID_ARGUMENTS, "No files given to process");
        }

        final Set<Path> filesToCompile = ConcurrentHashMap.newKeySet();
        // files to be deleted if binary is produced
        final Set<Path> outputtedFiles = ConcurrentHashMap.newKeySet();

        final Map<File, ExitValue> fileExitValues = goThroughAllFiles(filesToCompile, outputtedFiles);
        final Collection<ExitValue> exitValues = fileExitValues.values();
        final long totalFailed = exitValues
                .stream()
                .filter(ExitValue::isFailure)
                .count();
        if (totalFailed != 0) {
            return errReturn(
                    exitValues.stream()
                            .reduce((e1, e2) -> e1.isFailure() ? e1 : e2)
                            .get(),
                    "Could not process " + totalFailed + " file(s)"
            );
        }

        if (options.compileTarget().isPresent()) {
            logger.printVerbose("Compiling...");
            final int exitCode = compileCBatch(options.compileTarget().get(), filesToCompile);
            if (exitCode != 0) {
                return errReturn(ExitValue.C_COMPILATION_FAIL, "Compilation failed with exit code: " + exitCode);
            }

            for (final Path path : outputtedFiles) {
                logger.printVerboseFilename("Deleting output file", path.toString());
                InternalErrorException.runAndWrap(() -> Files.delete(path));
            }
        }
        logger.printVerbose("Successfully processed.");
        return ExitValue.SUCCESS;
    }

    private static Stream<File> getFileStream(SSCCOptions options) {
        if (options.debug())
            return getSimpleFileStream(options.filesToProcess());

        return getParallelFileStream(options.filesToProcess());
    }

    /**
     * Input sets must support concurrency
     *
     * @return exit value for each file
     */
    private Map<File, ExitValue> goThroughAllFiles(
            final Set<Path> filesToCompile,
            final Set<Path> outputtedFiles
    ) {
        final Map<File, ExitValue> exitValues = new ConcurrentHashMap<>();

        getFileStream(options).forEach(fileArg -> {
            if (fileArg.getFileType() != FileType.SSC) {
                logger.printVerboseFilename("Skipping processing of file", fileArg.fullName());
                filesToCompile.add(fileArg.toAbsolutePath());
                return;
            }

            final File outputFile = options.formatOnly()
                    ? options.formatOutputFile()
                    : fileArg.getChangedSuffix("c");

            try {
                final Optional<Path> processed = transpileFile(fileArg, outputFile);
                if (processed.isPresent()) {
                    final Path file = processed.get();
                    outputtedFiles.add(file);
                    filesToCompile.add(file);
                    exitValues.put(fileArg, ExitValue.SUCCESS);
                } else {
                    exitValues.put(fileArg, ExitValue.TRANSPILATION_FAIL);
                }
            } catch (RuntimeException e) {
                exitValues.put(fileArg, ExitValue.INTERNAL_ERROR);
                logger.printException(e);
            } finally {
                logger.printVerboseFilename("Processed", fileArg.absolutePathString());
            }
        });

        return exitValues;
    }

    private Optional<Path> transpileFile(final File file,
                                         final File workingFile) {
        logger.printVerboseFilename("Processing file", file.absolutePathString());

        final Path workingFileAbsolutePath = workingFile.toAbsolutePath();

        int errorCode;

        logger.printVerbose("Preprocessing file...");
        errorCode = preprocessSSCCode(file, workingFileAbsolutePath);
        if (errorCode != 0) {
            logger.printVerbose("Preprocessing failed with code: " + errorCode);
            return Optional.empty();
        }

        logger.printVerbose("Parsing preprocessed code...");
        final Either<List<SSCTranspilerException>, VisitorInput> result = VisitorInput.fromFile(workingFile, options);
        if (result.getLeft().isPresent()) {
            final List<SSCTranspilerException> exceptions = result.getLeft().get();
            exceptions.forEach(logger::printException);
            logger.printVerbose("Could not parse code.");
            return Optional.empty();
        }

        assert result.getRight().isPresent();
        final VisitorInput data = result.getRight().get();

        logger.printVerbose("Processing parsed SSC code...");
        if (!processSSCCode(data, workingFileAbsolutePath)) {
            logger.printVerbose("Failed to process SSC code.");
            return Optional.empty();
        }

        if (options.compileTarget().isPresent()) {
            /* don't verify if you're going to compile the files anyway */
            return Optional.of(workingFileAbsolutePath);
        }

        if (options.formatOnly()) {
            return Optional.of(workingFileAbsolutePath);
        }

        logger.printVerbose("Verifying...");
        errorCode = verifyCCode(workingFileAbsolutePath);
        if (errorCode != 0) {
            logger.printVerbose("Verification failed with exit code: " + errorCode);
            return Optional.empty();
        }

        return Optional.of(workingFileAbsolutePath);
    }

    private boolean processSSCCode(
            final VisitorInput data,
            final Path outputFile
    ) {
        final BaseConvertorVisitor visitor = options.formatOnly()
                ? new FormattingConvertor(data.tokens(), data.file())
                : new VisitorDispatcher(data);

        final String visited = visitor.visit(data.root());
        final String result;
        if (options.formatOnly()) {
            result = visited.lines()
                    .map(line -> line.stripTrailing() + "\n")
                    .collect(Collectors.joining("\n"));
        } else if (!visited.endsWith("\n")) {
            result = visited + "\n";
        } else {
            result = visited;
        }

        if (options.debug()) {
            visitor.debugPrintDump();
        }

        InternalErrorException.runAndWrap(() ->
                Files.writeString(outputFile, result, StandardOpenOption.TRUNCATE_EXISTING)
        );

        return visitor.hasNoErrors();
    }

    private int preprocessSSCCode(final File inFile,
                                  final Path outputFile) {
        return doProcess(ListBuilder
                .from(ccProcessArgBase)
                .plus("-E")
                .plusMany(options.getPreprocessorDefinitions())
                .plusMany(
                        "-D" + SSC_DEF_MACRO_STRING_NAME + "=" + SSC_DEF_MACRO_STRING_VALUE,
                        "-x", "c", inFile.absolutePathString(),
                        "-o", outputFile.toString()
                )
                .build()
        );
    }

    private int verifyCCode(final Path file) {
        return doProcess(ListBuilder
                .from(ccProcessArgBase)
                .plus("-fsyntax-only")
                .plus(file.toString())
                .build()
        );
    }

    private int compileCBatch(String binaryName, Set<Path> files) {
        final ListBuilder<String> argsBuilder = ListBuilder
                .from(ccProcessArgBase)
                .plusMapped(files, Path::toString)

                .plus("-o")
                .plus(binaryName)

                .plus("-L" + SSCLIB_HOME + "/dylib/")
                .plus("-lssclib")
                .plus("-Wl,-rpath," + SSCLIB_HOME + "/dylib/");
        if (options.debug()) {
            argsBuilder.plus("-v");
        }

        return doProcess(argsBuilder.build());
    }

    public synchronized static int doProcess(final List<String> args) {
        logger.printDebug(() -> "Creating a new process: " + String.join(" ", args));
        return InternalErrorException.getOrWrap(() ->
                new ProcessBuilder(args)
                        .inheritIO()
                        .start()
                        .waitFor()
        );
    }
}
