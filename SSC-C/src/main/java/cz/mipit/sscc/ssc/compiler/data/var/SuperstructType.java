package cz.mipit.sscc.ssc.compiler.data.var;

import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.util.collection.builder.ListBuilder;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

public class SuperstructType extends AbstractVariable {
    private final SuperStruct superstruct;
    private final SuperstructType returnType;

    private SuperstructType(
            SuperStruct superstruct,
            List<Pointer> pointers,
            String identifier,
            SuperstructType returnType
    ) {
        super(identifier, pointers);
        this.superstruct = Objects.requireNonNull(superstruct);
        this.returnType = returnType;
    }

    private SuperstructType(SuperStruct superstruct, List<Pointer> pointer, String identifier) {
        this(superstruct, pointer, identifier, null);
    }

    public static SuperstructType type(
            SuperStruct superstruct, List<Pointer> pointer) {
        return variable(superstruct, pointer, null);
    }

    public static SuperstructType variable(
            SuperStruct superstruct, List<Pointer> pointer, String identifier) {
        return new SuperstructType(superstruct, pointer, identifier);
    }

    public static SuperstructType function(
            SuperStruct superstruct,
            List<Pointer> pointers,
            String identifier,
            SuperstructType returnType
    ) {
        return new SuperstructType(superstruct, pointers, identifier, returnType);
    }


    public SuperstructType toFunction() {
        final SuperstructType funcVar = function(superstruct, pointers, identifier, this);
        assert funcVar.call().isPresent();
        return funcVar;
    }


    public SuperStruct getSuperstruct() {
        return superstruct;
    }

    @Override
    public String toString() {
        return String.format(
                "[ss %s %s]",
                superstruct.name(),
                pointers.stream().map(Pointer::toCString).collect(Collectors.joining(" ")) + " " + identifier
        );
    }

    public SuperstructType dereference() {
        return dereference(1);
    }

    public SuperstructType dereference(int nDerefs) {
        final List<Pointer> ls = ListBuilder.listCopy(pointers);
        for (int i = 0; i < nDerefs; i++) {
            ls.removeLast();
        }

        return variable(
                superstruct,
                ls,
                identifier
        );
    }

    public SuperstructType addressOf() {
        final List<Pointer> ls = ListBuilder
                .listCopy(pointers)
                .plus(Pointer.normal());

        return variable(
                superstruct,
                ls,
                identifier
        );
    }

    public Optional<SuperstructType> call() {
        return Optional.ofNullable(returnType);
    }
}
