package cz.mipit.sscc.ssc.compiler.visitors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.PostfixExpressionConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.PrimaryExpressionConvertor;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;

public class TypingConvertor extends FormattingConvertor {
    protected TypingConvertor(CommonTokenStream tokens, File currentFile) {
        super(tokens, currentFile);
    }

    /// implemented in {@link VisitorDispatcher} & {@link PrimaryExpressionConvertor}
    @Override
    public TypedExpression visitPrimaryExpression(SSCParser.PrimaryExpressionContext ctx) {
        return super.visitPrimaryExpression(ctx);
    }

    /// implemented in {@link VisitorDispatcher} & {@link PostfixExpressionConvertor}
    @Override
    public TypedExpression visitPostfixExpression(SSCParser.PostfixExpressionContext ctx) {
        return super.visitPostfixExpression(ctx);
    }

    // unaryExpression
    //    : ('++' | '--' | 'sizeof')* (
    //        postfixExpression
    //        | unaryOperator=('&' | '*' | '+' | '-' | '~' | '!') castExpression
    //        | gnuUnaryOperator=('__extension__' | '__real__' | '__imag__') castExpression
    //        | ('sizeof' | Alignof) ('(' typeName ')' | unaryExpression /* GNU */)
    //        | '&&' Identifier // GCC extension address of label
    //    )
    @Override
    public TypedExpression visitUnaryExpression(SSCParser.UnaryExpressionContext ctx) {
        int nDerefs = 0;
        Optional<SuperstructVariable> optVar = Optional.empty();

        final StringJoiner sj = new StringJoiner(" ");
        for (final ParseTree child : ctx.children) {
            switch (child) {
                // inline operator rule
                case Token tok -> sj.add(tok.getText());
                case TerminalNode terminal -> {
                    sj.add(visit(terminal).expression());
                    if (terminal.getSymbol().getType() == SSCParser.Star)
                        ++nDerefs;
                    else if (terminal.getSymbol().getType() == SSCParser.And)
                        --nDerefs;
                }

                case ParserRuleContext childCtx -> {
                    final TypedExpression typed = visit(childCtx);
                    sj.add(typed.expression());
                    optVar = typed.superstructVariable();
                }

                default -> throw new IllegalStateException("Unexpected child: " + child.getClass().getSimpleName());
            }
        }
//        if (ctx.postfixExpression() != null) {
//            optVar = visit(ctx.postfixExpression()).superstructVariable();
//        } else if (ctx.unaryOperator != null) {
//            final Optional<SuperstructVariable> prev = visit(ctx.castExpression()).superstructVariable();
//
//            final Token unaryOperator = ctx.unaryOperator;
//            if (unaryOperator.getType() == SSCParser.And) {
//                optVar = prev.map(SuperstructVariable::addressOf);
//            } else if (unaryOperator.getType() == SSCParser.Star) {
//                optVar = prev.map(SuperstructVariable::dereference);
//            } else {
//                optVar = prev;
//            }
//        } else {
//            optVar = Optional.empty();
//        }

        final int finalNDerefs = nDerefs;

        final Optional<SuperstructVariable> type = optVar.map(ss -> {
            if (finalNDerefs < -1) {
                throw getSSCLanguageException(
                        "Cannot take the address of immediate value",
                        ctx
                );
            }

            if (finalNDerefs == 0)
                return ss;

            if (finalNDerefs > 0)
                return ss.dereference(finalNDerefs);

            assert finalNDerefs == -1;
            return ss.addressOf();
        });

        return TypedExpression.maybeSuperstruct(
                sj.toString(),
                type
        );
    }

    // castExpression
    //    : {this.IsCast()}? '(' typeName ')' castExpression
    //    | unaryExpression
    //    | DigitSequence // for
    @Override
    public TypedExpression visitCastExpression(SSCParser.CastExpressionContext ctx) {
        if (ctx.unaryExpression() != null) {
            return visit(ctx.unaryExpression());
        }
        if (ctx.DigitSequence() != null) {
            return visit(ctx.DigitSequence());
        }

        if (!(this instanceof VisitorDispatcher dispatcher)) {
            return super.visitCastExpression(ctx);
        }

        final Optional<SuperstructVariable> optVar = SSCCUtil.getSSVariableFromTypeName(
                dispatcher,
                ctx.typeName()
        );

        return TypedExpression.maybeSuperstruct(super.visitCastExpression(ctx).expression(), optVar);
    }

    @Override
    public TypedExpression visitMultiplicativeExpression(SSCParser.MultiplicativeExpressionContext ctx) {
        if (ctx.castExpression().size() == 1) {
            return visit(ctx.castExpression().getFirst());
        }
        return super.visitMultiplicativeExpression(ctx);
    }

    @Override
    public TypedExpression visitAdditiveExpression(SSCParser.AdditiveExpressionContext ctx) {
        if (ctx.multiplicativeExpression().size() == 1) {
            return visit(ctx.multiplicativeExpression().getFirst());
        }
        return super.visitAdditiveExpression(ctx);
    }

    @Override
    public TypedExpression visitShiftExpression(SSCParser.ShiftExpressionContext ctx) {
        if (ctx.additiveExpression().size() == 1) {
            return visit(ctx.additiveExpression().getFirst());
        }
        return super.visitShiftExpression(ctx);
    }

    @Override
    public TypedExpression visitRelationalExpression(SSCParser.RelationalExpressionContext ctx) {
        if (ctx.shiftExpression().size() == 1) {
            return visit(ctx.shiftExpression().getFirst());
        }
        return super.visitRelationalExpression(ctx);
    }

    @Override
    public TypedExpression visitEqualityExpression(SSCParser.EqualityExpressionContext ctx) {
        if (ctx.relationalExpression().size() == 1) {
            return visit(ctx.relationalExpression().getFirst());
        }
        return super.visitEqualityExpression(ctx);
    }

    @Override
    public TypedExpression visitAndExpression(SSCParser.AndExpressionContext ctx) {
        if (ctx.equalityExpression().size() == 1) {
            return visit(ctx.equalityExpression().getFirst());
        }
        return super.visitAndExpression(ctx);
    }

    @Override
    public TypedExpression visitExclusiveOrExpression(SSCParser.ExclusiveOrExpressionContext ctx) {
        if (ctx.andExpression().size() == 1) {
            return visit(ctx.andExpression().getFirst());
        }
        return super.visitExclusiveOrExpression(ctx);
    }

    @Override
    public TypedExpression visitInclusiveOrExpression(SSCParser.InclusiveOrExpressionContext ctx) {
        if (ctx.exclusiveOrExpression().size() == 1) {
            return visit(ctx.exclusiveOrExpression().getFirst());
        }
        return super.visitInclusiveOrExpression(ctx);
    }

    @Override
    public TypedExpression visitLogicalAndExpression(SSCParser.LogicalAndExpressionContext ctx) {
        if (ctx.inclusiveOrExpression().size() == 1) {
            return visit(ctx.inclusiveOrExpression().getFirst());
        }
        return super.visitLogicalAndExpression(ctx);
    }

    @Override
    public TypedExpression visitLogicalOrExpression(SSCParser.LogicalOrExpressionContext ctx) {
        if (ctx.logicalAndExpression().size() == 1) {
            return visit(ctx.logicalAndExpression().getFirst());
        }
        return super.visitLogicalOrExpression(ctx);
    }

    // conditionalExpression
    //    : logicalOrExpression ('?' expression ':' conditionalExpression)?
    //    | 'if' logicalOrExpression 'then' expression 'else' conditionalExpression // SSC
    //    | logicalOrExpression 'else' conditionalExpression // SSC
    @Override
    public TypedExpression visitConditionalExpression(SSCParser.ConditionalExpressionContext ctx) {
        throw new IllegalStateException(
                "This method should never be called (TernaryOperatorConvertor should have been used)"
        );
    }

    // assignmentExpression
    //    : conditionalExpression
    //    | unaryExpression assignementOperator=('=' | '*=' | '/=' | '%=' | '+=' | '-=' | '<<=' | '>>=' | '&=' | '^=' | '|=') assignmentExpression
    //    | DigitSequence // for
    @Override
    public TypedExpression visitAssignmentExpression(SSCParser.AssignmentExpressionContext ctx) {
        if (ctx.DigitSequence() != null) {
            return super.visitAssignmentExpression(ctx);
        }

        if (ctx.conditionalExpression() != null) {
            return visit(ctx.conditionalExpression());
        }
        assert ctx.unaryExpression() != null;

        final TypedExpression unary = visit(ctx.unaryExpression());
        final TypedExpression nextAssignment = visit(ctx.assignmentExpression());

        if (!unary.typeEquals(nextAssignment) && unary.superstructVariable().isPresent()) {
            final String formatted = String.format(
                    """
                            
                                %s for %s
                            \s       !=
                                %s for %s""",
                    unary.superstructVariable().map(SuperstructVariable::toString).orElse("[none]"),
                    getLiteral(ctx.unaryExpression()),
                    nextAssignment.superstructVariable().map(SuperstructVariable::toString).orElse("[none]"),
                    getLiteral(ctx.assignmentExpression())
            );
            throw getSSCCallbackException(
                    "Types not equal: " + formatted,
                    ctx.unaryExpression(), ctx.assignmentExpression()
            );
        }

        final String ass = ctx.assignementOperator.getText();
        final String fmt = String.format(
                "%s %s %s",
                unary.expression(), ass, nextAssignment.expression()
        );

        return TypedExpression.maybeSuperstruct(
                fmt,
                unary.superstructVariable()
        );
    }

    // expression
    //    : assignmentExpression (',' assignmentExpression)*
    @Override
    public TypedExpression visitExpression(SSCParser.ExpressionContext ctx) {
        final StringJoiner joiner = new StringJoiner(", ");

        // this is done as an assertion
        @SuppressWarnings("OptionalAssignedToNull")
        Optional<SuperstructVariable> typeOfLastExpr = null;

        for (final SSCParser.AssignmentExpressionContext ass : ctx.assignmentExpression()) {
            final TypedExpression assEx = super.visitAssignmentExpression(ass);
            joiner.add(assEx.expression());
            if (ass == ctx.assignmentExpression().getLast()) {
                typeOfLastExpr = assEx.superstructVariable();
            }
        }

        return TypedExpression.maybeSuperstruct(
                joiner.toString(),
                Objects.requireNonNull(typeOfLastExpr)
        );
    }

    // constant
    //    : IntegerConstant
    //    | FloatingConstant
    //    //|   EnumerationConstant
    //    | CharacterConstant
    //    | predefinedConstant
    @Override
    public TypedExpression visitConstant(SSCParser.ConstantContext ctx) {
        final TypedExpression typedExpressionSuper = super.visitConstant(ctx);

        if (ctx.children.size() != 1) {
            throw new IllegalStateException();
        }

        final Optional<SuperstructVariable> optVar;
        if (ctx.children.getFirst() instanceof TerminalNode terminalNode) {
            // in case I ever decide to do all types
            optVar = switch (terminalNode.getSymbol().getType()) {
                default -> Optional.empty();
            };
        } else {
            optVar = Optional.empty();
        }

        return TypedExpression.maybeSuperstruct(
                typedExpressionSuper.expression(),
                optVar
        );
    }

    /// @see TypingConvertor#visitConstant(antlr.ssc.SSCParser.ConstantContext)
    @Override
    public TypedExpression visitPredefinedConstant(SSCParser.PredefinedConstantContext ctx) {
        return super.visitPredefinedConstant(ctx);
    }
}
