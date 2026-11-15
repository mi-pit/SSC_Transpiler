package cz.mipit.sscc.ssc.compiler.visitors;

public final class Disableable<T> {
    private boolean enabled;
    private final T item;

    public Disableable(T item) {
        enabled = true;
        this.item = item;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public T item() {
        return item;
    }

    public void disable() {
        this.enabled = false;
    }

    @Override
    public String toString() {
        if (!enabled) {
            return "disabled";
        }

        return item().toString();
    }
}
