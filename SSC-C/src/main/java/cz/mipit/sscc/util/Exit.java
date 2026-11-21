package cz.mipit.sscc.util;

public final class Exit {
    public static RuntimeException withCode(int e) {
        System.exit(e);
        return null; // unreachable
    }

    public static RuntimeException withCode(ExitValue e) {
        return withCode(e.ordinal());
    }
}
