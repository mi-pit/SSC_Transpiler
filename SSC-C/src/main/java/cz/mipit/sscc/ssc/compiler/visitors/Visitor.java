package cz.mipit.sscc.ssc.compiler.visitors;

import org.antlr.v4.runtime.ParserRuleContext;

abstract public class Visitor<T extends ParserRuleContext> {
    protected final VisitorDispatcher dispatcher;
    private final Class<T> m_class;

    protected Visitor(VisitorDispatcher dispatcher, Class<T> clazz) {
        this.dispatcher = dispatcher;
        m_class = clazz;
    }

    public Class<T> getContextClass() {
        return m_class;
    }
}
