package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import org.antlr.v4.runtime.ParserRuleContext;

public interface Collector<T extends ParserRuleContext> {
    void collect(T ctx);

    Class<T> getContextClass();
}
