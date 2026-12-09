package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

public class AssignmentConvertor extends Convertor<SSCParser.AssignmentExpressionContext> {
    public AssignmentConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.AssignmentExpressionContext.class);
    }

    // assignmentExpression
    //    : conditionalExpression
    //    | unaryExpression assignementOperator=('=' | '*=' | '/=' | '%=' | '+=' | '-=' | '<<=' | '>>=' | '&=' | '^=' | '|=') assignmentExpression
    //    | DigitSequence // for
    @Override
    public TypedExpression convert(SSCParser.AssignmentExpressionContext ctx) {
        if (ctx.unaryExpression() == null) {
            return dispatcher.visitSuper(ctx);
        }

        final TypedExpression unary = dispatcher.visit(ctx.unaryExpression());

        final TypedExpression visitedNextAssignment = dispatcher.visit(ctx.assignmentExpression());
        final String expr = unary.expression() + " " + ctx.assignementOperator.getText() + " " + visitedNextAssignment.expression();

        if (unary.isArrayLengthAccess()) {
            assert ctx.Assign() != null;
            throw dispatcher.getSSCLanguageException(
                    "Cannot assign array length",
                    ctx.Assign()
            );
        }

        return TypedExpression.maybeSuperstruct(expr, visitedNextAssignment.superstructVariable());
    }
}
