package cz.mipit.sscc.ssc.compiler.data.var;

import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.util.collection.builder.ListBuilder;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class SuperstructVariable extends AbstractVariable {
    private final SuperStruct superstruct;
    private final SuperstructVariable returnType;

    public SuperstructVariable(
            SuperStruct superstruct,
            List<Pointer> pointers,
            String identifier,
            SuperstructVariable returnType
    ) {
        super(identifier, pointers);
        this.superstruct = Objects.requireNonNull(superstruct);
        this.returnType = returnType;
    }

    public SuperstructVariable(SuperStruct superstruct, List<Pointer> pointer, String identifier) {
        this(superstruct, pointer, identifier, null);
    }


    public SuperstructVariable toFunction() {
        final SuperstructVariable funcVar = new SuperstructVariable(superstruct, pointers, identifier, this);
        assert funcVar.call().isPresent();
        return funcVar;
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

    public SuperstructVariable addressOf() {
        final List<Pointer> ls = ListBuilder
                .listCopy(pointers)
                .plus(Pointer.normal());

        return new SuperstructVariable(
                superstruct,
                ls,
                identifier
        );
    }

    public Optional<SuperstructVariable> call() {
        return Optional.ofNullable(returnType);
    }
}
