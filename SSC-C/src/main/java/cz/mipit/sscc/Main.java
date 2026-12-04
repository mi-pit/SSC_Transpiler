package cz.mipit.sscc;

import cz.mipit.sscc.args.ArgumentParser;
import cz.mipit.sscc.args.SSCCOptions;
import cz.mipit.sscc.ssc.compiler.SSCCompiler;
import cz.mipit.sscc.util.Exit;
import cz.mipit.sscc.util.ExitValue;

public final class Main {
    /**
     * Acts as argv[0]
     * todo?
     */
    public static final String SSCC_NAME = "sscc";

    private Main() {
    }

    public static final Logger logger = new Logger();

    public static void main(String[] args) {
        try {
            final SSCCOptions options = ArgumentParser.parse(args);
            logger.setOptions(options);
            logger.printDebug(() -> "Invocation: '" + String.join(" ", args) + "'");

            final SSCCompiler compiler = new SSCCompiler(options);
            final ExitValue ev = compiler.run();
            throw Exit.withCode(ev);
        } catch (Throwable e) {
            logger.printException(e);
            throw Exit.withCode(1);
        }
    }
}
