package cz.mipit.sscc.ssc.code;

import cz.mipit.sscc.args.SSCCOptions;
import cz.mipit.sscc.file.DirectoryTreeParser;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.compiler.SSCCompiler;
import cz.mipit.sscc.util.ExitValue;
import cz.mipit.sscc.util.collection.builder.HashSetBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

public class TestRun {
    private static final String DIRECTORY = "../ssc-examples";
    private static final Path VALID = Path.of(DIRECTORY, "valid");

    private static final Path SSCLIB_TESTS = Path.of(SSCCompiler.SSCLIB_HOME + "/tests/tests.ssc");

    private static final HashSetBuilder<File> FILES = HashSetBuilder
            .from(getInputFiles(VALID))
            .plus(File.fromPath(SSCLIB_TESTS));

    private static final String RESULT_BINARY_NAME = "test.bin";
    private static final Path RESULT_BINARY_PATH = Path.of(RESULT_BINARY_NAME);
    private static final File RESULT_BINARY_FILE = File.fromPath(RESULT_BINARY_PATH);

    private static final Function<File, File> FILE_TO_BINARY = file -> file.getChangedSuffix(null);

    @AfterAll
    static void deleteJunkFiles() {
        for (final File file : FILES) {
            Assertions.assertEquals("ssc", file.suffix());
            final File correspondingCFile = FILE_TO_BINARY.apply(file);
            Assertions.assertDoesNotThrow(() -> Files.deleteIfExists(correspondingCFile.toPath()));
        }
    }

    @Test
    void testSuccesses() {
        if (true) return;
        test(false);
    }

    private void test(boolean checkLeaks) {
        System.out.println("TESTING");
        System.out.println("> " + (checkLeaks ? "" : "not ") + "checking leaks");

        FILES.parallelStream().forEach(file -> {
            Assertions.assertEquals(RESULT_BINARY_PATH, RESULT_BINARY_FILE.toPath());
            final SSCCompiler compiler = getCompilerOfFile(file, FILE_TO_BINARY.apply(file));
            final ExitValue exitValue = Assertions.assertDoesNotThrow(
                    compiler::run,
                    inFileFormatted(file)
            );
            Assertions.assertSame(ExitValue.SUCCESS, exitValue, inFileFormatted(file));
            Assertions.assertTrue(Files.exists(RESULT_BINARY_PATH));
        });

        System.out.println("All compiled");

        FILES.parallelStream().map(FILE_TO_BINARY).forEach(bin -> {
            System.out.println("Running " + bin.fullName());
            Assertions.assertEquals(bin.name(), bin.fullName());
            final List<String> exe = checkLeaks ? List.of(
                    "leaks", // macos
                    "-quiet",
                    "--atExit",
                    "--",
                    RESULT_BINARY_FILE.absolutePathString()
            ) : List.of(
                    RESULT_BINARY_FILE.absolutePathString()
            );
            final int exitValue2 = Assertions.assertDoesNotThrow(() ->
                    new ProcessBuilder(exe)
                            .start()
                            .waitFor()
            );
            Assertions.assertEquals(0, exitValue2, inFileFormatted(bin));
        });
    }

    private static String inFileFormatted(File file) {
        return "In file '%s'".formatted(file);
    }

    private static Set<File> getInputFiles(Path dir) {
        final Set<File> files;
        try {
            files = DirectoryTreeParser.getFilesInDirectory(dir, Set.of("ssc"));
        } catch (IOException e) {
            throw Assertions.<RuntimeException>fail(e);
        }
        return files;
    }

    private static SSCCompiler getCompilerOfFile(File inFile, File outFile) {
        final SSCCOptions options = SSCCOptions.newWithDefaults();
        options.addFile(inFile);
        options.setCompileTarget(outFile.absolutePathString());

        return new SSCCompiler(options);
    }
}
