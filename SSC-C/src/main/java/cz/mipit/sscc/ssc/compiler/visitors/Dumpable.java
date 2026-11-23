package cz.mipit.sscc.ssc.compiler.visitors;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;


public final class Dumpable {
    public static final class DumpableList {
        private final List<String> ls = new ArrayList<>();

        public void dumpTo(StringJoiner s) {
            dumpTo(s, "");
        }

        public void dumpTo(StringJoiner s, String indent) {
            ls
                    .stream()
                    .map(indent::concat)
                    .forEachOrdered(s::add);
            ls.clear();
        }

        public DumpableList add(String item) {
            ls.add(item);
            return this;
        }

        public boolean isEmpty() {
            return ls.isEmpty();
        }
    }

    private final DumpableList before;
    private final DumpableList after;

    public DumpableList after() {
        return after;
    }

    public DumpableList before() {
        return before;
    }

    public Dumpable() {
        before = new DumpableList();
        after = new DumpableList();
    }
}
