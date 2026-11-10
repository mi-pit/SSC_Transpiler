package cz.mipit.sscc.util.exception;

import cz.mipit.sscc.util.func.ThrowingRunnable;
import cz.mipit.sscc.util.func.ThrowingSupplier;

public class InternalErrorException extends RuntimeException {
    public InternalErrorException(String message) {
        super(message);
    }

    public static void runAndWrap(ThrowingRunnable runnable) {
        try {
            runnable.run();
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    public static <T> T getOrWrap(ThrowingSupplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Throwable e) {
            throw new InternalErrorException(e.getMessage());
        }
    }
}
