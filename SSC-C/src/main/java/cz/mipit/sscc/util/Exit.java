package cz.mipit.sscc.util;

public class Exit {
    public static RuntimeException withCode(int e) {
        System.exit(e);
        return null; // unreachable
    }
}
