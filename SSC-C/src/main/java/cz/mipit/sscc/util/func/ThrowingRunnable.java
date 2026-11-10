package cz.mipit.sscc.util.func;

@FunctionalInterface
public interface ThrowingRunnable {
    void run() throws Throwable;
}
