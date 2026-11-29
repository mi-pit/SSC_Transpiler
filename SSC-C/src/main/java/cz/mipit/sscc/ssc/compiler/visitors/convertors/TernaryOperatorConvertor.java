package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

public class TernaryOperatorConvertor extends Convertor<SSCParser.ConditionalExpressionContext> {
    // // ISO C: conditional-expression (6.5.16)
    // conditionalExpression
    //     : logicalOrExpression ('?' expression ':' conditionalExpression)?
    //     | 'if' logicalOrExpression 'then' expression 'else' conditionalExpression    // SSC
    //     | logicalOrExpression 'else' conditionalExpression                           // SSC
    //     ;
    public TernaryOperatorConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.ConditionalExpressionContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.ConditionalExpressionContext ctx) {
        if (ctx.Else() == null) {
            return dispatcher.visitSuper(ctx);
        }
        assert ctx.Else() != null;
        assert ctx.logicalOrExpression() != null;
        assert ctx.conditionalExpression() != null;

        final TypedExpression fstPart;
        final TypedExpression middlePart;
        final TypedExpression lastPart;

        //     | logicalOrExpression 'else' conditionalExpression // SSC
        final TypedExpression visitedOrExpr = dispatcher.visit(ctx.logicalOrExpression());
        if (ctx.If() == null) {
            fstPart = visitedOrExpr;
            middlePart = visitedOrExpr;
        } else {
            fstPart = visitedOrExpr;
            middlePart = dispatcher.visit(ctx.expression());
        }
        lastPart = dispatcher.visit(ctx.conditionalExpression());

        lastPart.superstructVariable().ifPresent(v1 ->
                middlePart.superstructVariable().ifPresent(v2 -> {
                            if (v1 != v2)
                                throw dispatcher.getSSCLanguageException(
                                        "Type of middle expression is equal to the type of the last expression",
                                        ctx
                                );
                        }
                )
        );

        return TypedExpression.maybeSuperstruct(
                String.format("%s ? %s : %s", fstPart.expression(), middlePart.expression(), lastPart.expression()),
                lastPart.superstructVariable()
        );
    }
}
