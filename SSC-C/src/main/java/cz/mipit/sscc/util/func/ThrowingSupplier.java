package cz.mipit.sscc.util.func;

@FunctionalInterface
public interface ThrowingSupplier<T> {
    T get() throws Throwable;
}
