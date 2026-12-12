package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.SSCCUtil;

import java.util.function.Supplier;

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
        final TypedExpression logicalOrVisited = dispatcher.visit(ctx.logicalOrExpression());
        if (ctx.Else() == null) {
            if (ctx.Colon() == null) {
                return logicalOrVisited;
            }
            final TypedExpression exprVisited = dispatcher.visit(ctx.expression());
            final TypedExpression condVisited = dispatcher.visit(ctx.conditionalExpression());

            throwIfTypesNotEqual(
                    exprVisited,
                    condVisited,
                    () -> dispatcher.getSSCCallbackException(
                            "Types not equal", ctx.expression(), ctx.conditionalExpression()
                    )
            );

            return TypedExpression.maybeSuperstruct(
                    String.format(
                            "%s ? %s : %s",
                            logicalOrVisited.expression(),
                            exprVisited.expression(),
                            condVisited.expression()
                    ),
                    exprVisited.superstructVariable()
            );
        }

        assert ctx.Else() != null;
        assert ctx.logicalOrExpression() != null;
        assert ctx.conditionalExpression() != null;

        final TypedExpression fstPart;
        final TypedExpression middlePart;
        final TypedExpression lastPart;

        if (ctx.If() == null) {
            //     | logicalOrExpression 'else' conditionalExpression // SSC
            final String ident = SSCCUtil.createUniqueName(
                    "__ssc_imm_val",
                    dispatcher.getCurrentFunctionName()
            );
            dispatcher.blockItems.before().add("const auto " + ident + " = (" + logicalOrVisited.expression() + ");");
            fstPart = middlePart = TypedExpression.maybeSuperstruct(
                    ident,
                    logicalOrVisited.superstructVariable()
            );
        } else {
            // if then else
            fstPart = logicalOrVisited;
            middlePart = dispatcher.visit(ctx.expression());
        }
        lastPart = dispatcher.visit(ctx.conditionalExpression());

        throwIfTypesNotEqual(
                middlePart,
                lastPart,
                () -> dispatcher.getSSCLanguageException(
                        "Type of middle expression is equal to the type of the last expression",
                        ctx
                )
        );

        return TypedExpression.maybeSuperstruct(
                String.format("%s ? %s : %s", fstPart.expression(), middlePart.expression(), lastPart.expression()),
                lastPart.superstructVariable()
        );
    }

    private void throwIfTypesNotEqual(
            TypedExpression middlePart,
            TypedExpression lastPart,
            Supplier<SSCTranspilerException> exceptionSupplier
    ) {
        if (!middlePart.typeEquals(lastPart)) {
            throw exceptionSupplier.get();
        }
    }
}
