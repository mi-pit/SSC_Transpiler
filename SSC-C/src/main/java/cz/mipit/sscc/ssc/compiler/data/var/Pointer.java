package cz.mipit.sscc.ssc.compiler.data.var;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.collection.builder.ListBuilder;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class Pointer {
    private static final Pointer CONST = new Pointer(List.of("const"));
    private static final List<Pointer> ONE_CONST = List.of(CONST);

    private static final Pointer BARE = new Pointer();
    private static final List<Pointer> ONE_BARE = List.of(BARE);


    private final List<String> qualifiers;

    private Pointer(final List<String> qualifiers) {
        this.qualifiers = qualifiers;
    }

    private Pointer() {
        this(List.of());
    }


    public static Pointer normal() {
        return BARE;
    }

    public static Pointer qualified(List<String> qualifiers) {
        return new Pointer(qualifiers);
    }


    public static List<Pointer> oneNormal() {
        return ONE_BARE;
    }

    public static List<Pointer> oneQualified(List<String> qualifiers) {
        return List.of(qualified(qualifiers));
    }

    public static List<Pointer> oneConst() {
        return ONE_CONST;
    }

    public static List<Pointer> none() {
        return List.of();
    }


    public static List<Pointer> combine(
            final List<Pointer> pointers,
            final List<Pointer> others
    ) {
        final List<Pointer> result = new ArrayList<>(pointers);
        result.addAll(others);

        return result;
    }

    public static int getPointerLevelFromDeclarator(
            final SSCParser.DeclaratorContext declarator
    ) {
        int level = 0;

        for (final SSCParser.PointerContext pointerCtx : declarator.pointer()) {
            for (final ParseTree child : pointerCtx.children) {
                if (child instanceof TerminalNode t) {
                    assert t.getText().equals("*") || t.getText().equals("^");
                    level++;
                }
            }
        }

        return level;
    }

    public static List<Pointer> fromDeclarator(
            VisitorDispatcher dispatcher,
            SSCParser.DeclaratorContext declarator
    ) {
        return fromPointerCtxLs(dispatcher, declarator.pointer());
    }

    private static List<Pointer> fromPointerCtxLs(
            VisitorDispatcher dispatcher,
            List<SSCParser.PointerContext> pointerCtxList
    ) {
        if (pointerCtxList == null) {
            return Pointer.none();
        }

        final List<Pointer> result = new ArrayList<>();
        for (final SSCParser.PointerContext pointerCtx : pointerCtxList) {
            List<String> prevQuals = null;

            for (final ParseTree child : pointerCtx.children) {
                if (child instanceof TerminalNode t) {
                    assert t.getText().equals("*") || t.getText().equals("^");
                    if (prevQuals != null) {
                        result.add(
                                Pointer.qualified(prevQuals)
                        );
                    } else {
                        result.add(
                                Pointer.normal()
                        );
                    }
                    prevQuals = new ArrayList<>();
                } else if (child instanceof SSCParser.TypeQualifierContext typeQualCtx) {
                    assert prevQuals != null : "* | ^ always precedes type qualifier";
                    prevQuals.add(
                            dispatcher.visit(typeQualCtx).expression()
                    );
                }
            }
        }

        return result;
    }

    public static List<Pointer> fromAbstractDeclarator(
            final VisitorDispatcher dispatcher,
            final SSCParser.AbstractDeclaratorContext abstractDeclarator
    ) {
        if (abstractDeclarator == null || abstractDeclarator.pointer() == null) {
            return Pointer.none();
        }

        return fromPointerCtxLs(dispatcher, ListBuilder.with(abstractDeclarator.pointer()));
    }


    public String toCString() {
        return "*" + String.join(" ", qualifiers);
    }

    public List<String> qualifiers() {
        return Collections.unmodifiableList(qualifiers);
    }

    @Override
    public String toString() {
        return "ptr={"
               + toCString()
               + '}';
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass())
            return false;
        Pointer pointer = (Pointer) o;
        return Objects.equals(qualifiers, pointer.qualifiers);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(qualifiers);
    }
}
