package cz.mipit.sscc.ssc.compiler.data.var;

import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.util.collection.builder.ListBuilder;

import java.util.List;
import java.util.Objects;

public class SuperstructVariable extends AbstractVariable {
    private final SuperStruct superstruct;

    public SuperstructVariable(SuperStruct superstruct, List<Pointer> pointer, String identifier) {
        super(identifier, pointer);
        this.superstruct = Objects.requireNonNull(superstruct);
    }

    public SuperStruct getSuperstruct() {
        return superstruct;
    }

    @Override
    public String toString() {
        return String.format("[ss %s %s]", superstruct.name(), super.createAbstractDeclarator());
    }

    public SuperstructVariable dereference() {
        return dereference(1);
    }

    public SuperstructVariable dereference(int nDerefs) {
        final List<Pointer> ls = ListBuilder.listCopy(pointers);
        for (int i = 0; i < nDerefs; i++) {
            ls.removeLast();
        }

        return new SuperstructVariable(
                superstruct,
                ls,
                identifier
        );
    }
}
