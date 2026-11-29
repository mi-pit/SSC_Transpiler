package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.Visitor;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import org.antlr.v4.runtime.ParserRuleContext;

public abstract class Convertor<T extends ParserRuleContext> extends Visitor<T> {
    public Convertor(VisitorDispatcher dispatcher, Class<T> clazz) {
        super(dispatcher, clazz);
    }

    /**
     * Converts the context to a string.
     * <p>
     * Implementations should use the dispatcher to recursively visit child contexts when applicable.
     * </p>
     */
    abstract public TypedExpression convert(T ctx);
}
