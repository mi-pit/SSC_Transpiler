package cz.mipit.sscc.ssc.compiler.data.var;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Represents stuff like `*const * ‹identifier›`, which is common between all kinds of variables
 */
abstract public class AbstractVariable {
    protected final String identifier;
    protected final List<Pointer> pointers;

    public AbstractVariable(String identifier, List<Pointer> pointers) {
        this.identifier = identifier;
        this.pointers = Objects.requireNonNull(pointers);
    }

    public String getIdentifier() {
        return identifier;
    }

    public List<Pointer> getPointers() {
        return List.copyOf(pointers);
    }

    protected final String createAbstractDeclarator() {
        return pointers.stream().map(Pointer::toCString).collect(Collectors.joining(" ")) + " " + identifier;
    }


    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass())
            return false;
        final AbstractVariable v = (AbstractVariable) o;
        return Objects.equals(identifier, v.identifier) && Objects.equals(pointers, v.pointers);
    }

    @Override
    public int hashCode() {
        return Objects.hash(identifier, pointers);
    }
}
