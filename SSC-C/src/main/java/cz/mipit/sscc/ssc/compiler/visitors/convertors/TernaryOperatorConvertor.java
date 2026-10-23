package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

public class TernaryOperatorConvertor extends AbstractConvertor<SSCParser.ConditionalExpressionContext> {
    // // ISO C: conditional-expression (6.5.16)
    // conditionalExpression
    //     : logicalOrExpression ('?' expression ':' conditionalExpression)?
    //     | 'if' logicalOrExpression 'then' expression 'else' conditionalExpression // SSC
    //     | logicalOrExpression 'else' conditionalExpression // SSC
    //     ;
    public TernaryOperatorConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.ConditionalExpressionContext.class);
    }

    @Override
    public String convert(SSCParser.ConditionalExpressionContext ctx) {
        if (ctx.Else() == null) {
            return dispatcher.visitSuper(ctx);
        }
        assert ctx.If() != null;
        assert ctx.Then() != null;
        assert ctx.Else() != null;
        assert ctx.logicalOrExpression() != null;
        assert ctx.expression() != null;
        assert ctx.conditionalExpression() != null;

        final String fstPartString;
        final String middlePartString;
        final String lastPartString;

        //     | logicalOrExpression 'else' conditionalExpression // SSC
        if (ctx.If() == null) {
            fstPartString = middlePartString = dispatcher.visit(ctx.logicalOrExpression());
        } else {
            fstPartString = dispatcher.visit(ctx.logicalOrExpression());
            middlePartString = dispatcher.visit(ctx.expression());
        }
        lastPartString = dispatcher.visit(ctx.conditionalExpression());
        return "%s ? %s : %s".formatted(fstPartString, middlePartString, lastPartString);
    }
}
