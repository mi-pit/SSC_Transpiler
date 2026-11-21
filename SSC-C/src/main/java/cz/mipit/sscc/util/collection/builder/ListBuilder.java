package cz.mipit.sscc.util.collection.builder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.function.Supplier;

public final class ListBuilder<T>
        extends AbstractCollectionBuilder<ListBuilder<T>, List<T>, T>
        implements List<T> {
    public static final int DEFAULT_CAPACITY = 16;

    private ListBuilder(Supplier<List<T>> supplier) {
        super(supplier, ListBuilder::listCopy);
    }

    private ListBuilder() {
        this(DEFAULT_CAPACITY);
    }

    private ListBuilder(int capacity) {
        this(() -> new ArrayList<>(capacity));
    }


    public static <T> ListBuilder<T> from(Collection<T> copyOf) {
        final int cap = Math.max(copyOf.size(), DEFAULT_CAPACITY);
        return new ListBuilder<T>(cap)
                .plusMany(copyOf);
    }

    @SafeVarargs
    public static <T> ListBuilder<T> with(T... item) {
        return new ListBuilder<T>().plusMany(item);
    }

    public static <T> ListBuilder<T> empty() {
        return new ListBuilder<>();
    }

    public static <T> ListBuilder<T> withCapacity(int capacity) {
        return new ListBuilder<>(capacity);
    }


    public <O> ListBuilder<O> map(
            final Function<T, O> mapper
    ) {
        final ListBuilder<O> lb = ListBuilder.withCapacity(_collection.size());
        return lb.plusMapped(_collection, mapper);
    }

    /**
     * Returns an immutable list, built from the original by using {@link ListBuilder#listCopy(List)}.
     * This operation is idempotent, and has no effect on the original collection.
     *
     * @return a new immutable list
     */
    @Override
    public List<T> build() {
        // overridden for docs
        return super.build();
    }


    /**
     * This static function returns a copy of the original list.
     * <p>
     * Items may be null
     * </p>
     *
     * @param list list to be copied
     * @param <T>  item type
     * @return modifiable list with the items from the parameter
     */
    public static <T> List<T> listCopy(List<T> list) {
        return new ArrayList<>(Objects.requireNonNull(list, "no list to copy"));
    }


    @Override
    public String toString() {
        final StringJoiner joiner = new StringJoiner(", ");
        for (T item : _collection) {
            joiner.add(item.toString());
        }
        return "ListBuilder{" + joiner + "}";
    }

    @Override
    public boolean addAll(int index, Collection<? extends T> c) {
        return _collection.addAll(c);
    }

    @Override
    public T get(int index) {
        return _collection.get(index);
    }

    @Override
    public T set(int index, T element) {
        return _collection.set(index, element);
    }

    @Override
    public void add(int index, T element) {
        _collection.add(index, element);
    }

    @Override
    public T remove(int index) {
        return _collection.remove(index);
    }

    @Override
    public int indexOf(Object o) {
        return _collection.indexOf(o);
    }

    @Override
    public int lastIndexOf(Object o) {
        return _collection.lastIndexOf(o);
    }

    @Override
    public ListIterator<T> listIterator() {
        return _collection.listIterator();
    }

    @Override
    public ListIterator<T> listIterator(int index) {
        return _collection.listIterator(index);
    }

    @Override
    public List<T> subList(int fromIndex, int toIndex) {
        return _collection.subList(fromIndex, toIndex);
    }
}
