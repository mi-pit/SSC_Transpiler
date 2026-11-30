package cz.mipit.sscc.util;

public final class Exit {
    public static class Void extends RuntimeException {
    }

    public static Void withCode(int e) {
        System.exit(e);
        return null; // unreachable
    }

    public static Void withCode(ExitValue e) {
        return withCode(e.ordinal());
    }
}
