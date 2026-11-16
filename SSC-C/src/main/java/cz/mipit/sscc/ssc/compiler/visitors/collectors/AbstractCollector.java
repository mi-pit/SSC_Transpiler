package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import org.antlr.v4.runtime.ParserRuleContext;

public abstract class AbstractCollector<T extends ParserRuleContext> implements Collector<T> {
    protected final VisitorDispatcher dispatcher;
    private final Class<T> clazz;

    public AbstractCollector(VisitorDispatcher dispatcher, Class<T> clazz) {
        this.dispatcher = dispatcher;
        this.clazz = clazz;
    }

    @Override
    public Class<T> getContextClass() {
        return clazz;
    }
}
