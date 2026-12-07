package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

/**
 * Turns a type-specifier template-dispatch (e.g. {@code List<int>}) into a C-valid
 * {@code struct} + {@code ‹visited template-dispatch›}
 */
public class TypeSpecifierConvertor extends Convertor<SSCParser.TypeSpecifierContext> {
    public TypeSpecifierConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.TypeSpecifierContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.TypeSpecifierContext ctx) {
        if (ctx.templateDispatch() == null) {
            return dispatcher.visitSuper(ctx);
        }

        final StringBuilder result = new StringBuilder();

        if (ctx.Superstruct() == null) {
            result.append("struct ");
        }
        result.append(
                dispatcher.visitSuper(ctx).expression()
        );

        return TypedExpression.nonSuperstruct(result.toString());
    }
}
