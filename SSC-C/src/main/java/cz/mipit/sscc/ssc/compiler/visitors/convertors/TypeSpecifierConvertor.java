package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

public class TypeSpecifierConvertor extends AbstractConvertor<SSCParser.TypeSpecifierContext> {
    public TypeSpecifierConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.TypeSpecifierContext.class);
    }

    @Override
    public String convert(SSCParser.TypeSpecifierContext ctx) {
        if (ctx.templateDispatch() == null) {
            return dispatcher.visitSuper(ctx);
        }

        final StringBuilder result = new StringBuilder();

        if (ctx.Superstruct() == null) {
            result.append("struct ");
        }
        result.append(
                dispatcher.visitSuper(ctx)
        );

        return result.toString();
    }
}
