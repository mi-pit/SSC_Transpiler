package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.lambda.LambdaFunction;
import cz.mipit.sscc.ssc.compiler.data.var.AbstractVariable;
import cz.mipit.sscc.ssc.compiler.data.var.LambdaVariable;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.Util;
import cz.mipit.sscc.util.collection.Box;
import org.antlr.v4.runtime.misc.Pair;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.stream.Collectors;

public class SwitchExpressionConvertor extends Convertor<SSCParser.SwitchExpressionContext> {
    public SwitchExpressionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SwitchExpressionContext.class);
    }

    //  'swex' '(' expression ')' '->' typeName '{'
    //      branch+
    //  '}'
    @Override
    public TypedExpression convert(SSCParser.SwitchExpressionContext ctx) {
        if (dispatcher.getCurrentFunctionName() == null) {
            throw dispatcher.getSSCLanguageException(
                    "Switch expressions may not be used outside of functions", ctx
            );
        }

        dispatcher.externalDeclarations.before().add("\n#include <ssclib/.internal/hash.h>\n");

        final SSCParser.TypeNameContext typeName = ctx.typeName();

        final String surroundingFunctionName = dispatcher.getCurrentFunctionName().canonical();
        final String swexFunctionName = SSCCUtil.createNameWithID("__ssc_swex_fn", surroundingFunctionName);

        final String returnTypeIdentifier = SSCCUtil.createTypedef(
                dispatcher,
                "__ssc_swex_type",
                surroundingFunctionName,
                typeName
        );

        final List<LambdaVariable> captures = dispatcher.state.nonGlobalVariables(); // TODO: only pass the used ones
        final String capturesAsParams = captures.stream()
                .map(AbstractVariable::getIdentifier)
                .collect(Collectors.joining(", "));

        final ExpressionType type;
        final String body;
        {
            final Pair<ExpressionType, String> typeAndBody = getParameterAndBody(
                    ctx, surroundingFunctionName, returnTypeIdentifier, captures, capturesAsParams
            );
            type = typeAndBody.a;
            body = typeAndBody.b;
        }

        final String paramType = type.getParameterType();
        final String param = paramType + " hash";

        final LambdaFunction lambda = LambdaFunction.withCaptures(
                dispatcher,
                swexFunctionName,
                surroundingFunctionName,
                returnTypeIdentifier,
                "",
                body,
                param,
                captures,
                true
        );
        assert lambda.getName().equals(swexFunctionName);

        dispatcher.externalDeclarations.before().add(lambda.getHeader() + ";");
        dispatcher.externalDeclarations.after().add(lambda.getDefinition());

        final String expression = dispatcher.visit(ctx.expression()).expression();
        final String hashedExpression = type.getPassedValue(expression);

        return TypedExpression.maybeSuperstruct(
                String.format("%s( %s )", lambda.getName(), hashedExpression),
                LambdaConvertor.getLambdaReturnTypeAsVariable(
                        dispatcher,
                        typeName
                )
        );
    }

    // switchExpressionBranch
    //    : ('case' (constant | StringLiteral) '=>' switchExpressionResult)
    //    | ('default'                         '=>' switchExpressionResult)
    private Pair<ExpressionType, String> getParameterAndBody(
            final SSCParser.SwitchExpressionContext ctx,
            final String surroundingFunctionName,
            final String returnType,
            final List<LambdaVariable> captures,
            final String capturesAsParams
    ) {
        final StringJoiner body = new StringJoiner("\n", "{\n    switch ( hash ) {\n", "\n    }\n}");

        final Box<SSCParser.SwitchExpressionBranchContext> defaultBranchCtx = new Box<>();
        final Box<ExpressionType> switchedType = new Box<>();

        final boolean[] alreadyParsedBools = new boolean[2];
        final Set<String> alreadyParsedStrings = new HashSet<>();
        final Set<Long> hashes = new HashSet<>();

        for (final SSCParser.SwitchExpressionBranchContext branchCtx : ctx.switchExpressionBranch()) {
            if (branchCtx.Case() != null) {
                processCaseBranch(
                        surroundingFunctionName, returnType, captures, branchCtx,
                        switchedType, alreadyParsedBools, alreadyParsedStrings, hashes, body
                );
                continue;
            }

            if (alreadyParsedBools[0] && alreadyParsedBools[1]) {
                throw dispatcher.getSSCLanguageException(
                        "Default branch used in a boolean switch expression after defining both true and false branch",
                        branchCtx
                );
            }
            processDefaultBranch(
                    surroundingFunctionName, returnType, captures,
                    branchCtx, defaultBranchCtx, body
            );
        }

        if (switchedType.item == null) {
            throw dispatcher.getSSCLanguageException(
                    "Switch expression must have at least one non-default branch", ctx
            );
        }

        final String un = "__builtin_unreachable";
        final String unreachable = dispatcher.state.symbolTable().resolve(un) != null ? un : "(void) 0";
        final String returnStmt = "void".equals(returnType) ? "return" : "return 0";
        body.add("""
                \s   }
                
                    {
                        %s;
                        %s;"""
                .formatted(unreachable, returnStmt));

        return new Pair<>(switchedType.item, body.toString());
    }

    private void processCaseBranch(
            String surroundingFunctionName,
            String returnType,
            List<LambdaVariable> captures,
            SSCParser.SwitchExpressionBranchContext branchCtx,
            Box<ExpressionType> switchedType,
            boolean[] alreadyParsedBools,
            Set<String> alreadyParsedStrings,
            Set<Long> hashes,
            StringJoiner body
    ) {
        assert branchCtx.Default() == null;

        final SSCParser.SwitchExpressionCaseExpressionContext expressionCtx = branchCtx.switchExpressionCaseExpression().getFirst();
        final ExpressionType typeOfExpressionInCurrentCase;
        if (expressionCtx.negatableConstant() != null) {
            typeOfExpressionInCurrentCase = ExpressionType.fromConstant(
                    dispatcher, expressionCtx.negatableConstant().constant()
            );
        } else {
            typeOfExpressionInCurrentCase = ExpressionType.fromConstant(expressionCtx.StringLiteral());
        }
        if (switchedType.item == null) {
            switchedType.item = typeOfExpressionInCurrentCase;
        } else if (switchedType.item != typeOfExpressionInCurrentCase) {
            throw dispatcher.getSSCLanguageException(
                    "Value in branch does not match other branches. Expected '" + switchedType.item + "'" +
                    ", got '" + typeOfExpressionInCurrentCase + "'",
                    expressionCtx.negatableConstant() == null
                            ? expressionCtx.negatableConstant()
                            : expressionCtx.StringLiteral()
            );
        }

        final String expression = convertExpression(
                branchCtx.switchExpressionResult(),
                surroundingFunctionName,
                returnType,
                captures
        );

        final String branch;
        if ("void".equals(returnType)) {
            branch = String.format(
                    """
                                        %s;
                                        return;
                            """,
                    expression
            );
        } else {
            branch = String.format(
                    """
                                        return %s
                            """,
                    expression
            );
        }
        for (SSCParser.SwitchExpressionCaseExpressionContext exprCtx : branchCtx.switchExpressionCaseExpression()) {
            final String case_ = dispatcher.visit(branchCtx.Case()).expression();
            final String constant = convertConstant(
                    exprCtx.negatableConstant() != null
                            ? Either.left(exprCtx.negatableConstant())
                            : Either.right(exprCtx.StringLiteral()),
                    switchedType,
                    alreadyParsedStrings,
                    hashes,
                    alreadyParsedBools
            );

            final String caseLabel = String.format(
                    """
                                    %s %s:
                            """,
                    case_, constant
            );

            body.add(caseLabel + branch);
        }
    }

    private void processDefaultBranch(
            String surroundingFunctionName,
            String returnType,
            List<LambdaVariable> captures,
            SSCParser.SwitchExpressionBranchContext branchCtx,
            Box<SSCParser.SwitchExpressionBranchContext> defaultBranchCtx,
            StringJoiner body
    ) {
        if (defaultBranchCtx.item != null) {
            throw dispatcher.getSSCCallbackException(
                    "Duplicate default branch in switch expression",
                    branchCtx,
                    defaultBranchCtx.item
            );
        }

        final String returnExpression = convertExpression(
                branchCtx.switchExpressionResult(),
                surroundingFunctionName,
                returnType,
                captures
        );
        final String returnStmt = ("void".equals(returnType) ? "%s; return" : "return %s").formatted(returnExpression);

        body.add(String.format(
                """
                                default:
                        \s           %s;""",
                returnStmt
        ));
        defaultBranchCtx.item = branchCtx;
    }

    private String convertConstant(
            final Either<SSCParser.NegatableConstantContext, TerminalNode> constantOrStringLiteral,
            final Box<ExpressionType> switchedType,
            final Set<String> alreadyParsedStrings,
            final Set<Long> hashes,
            final boolean[] boolBranches
    ) {
        return switch (switchedType.item) {
            case INTEGRAL, UNSIGNED, CHARACTER -> {
                if (constantOrStringLiteral.getLeft().isEmpty()) {
                    final TerminalNode strLit = constantOrStringLiteral.getRight().get();
                    throw dispatcher.getSSCLanguageException(
                            "Invalid case constant: expected '" + switchedType.item + "'" +
                            ", got '" + ExpressionType.fromConstant(strLit) + "'",
                            strLit
                    );
                }
                yield dispatcher.visit(constantOrStringLiteral.getLeft().get()).expression();
            }

            case BOOL -> {
                if (constantOrStringLiteral.getLeft().isEmpty()) {
                    final TerminalNode ctx = constantOrStringLiteral.getRight().get();
                    throw dispatcher.getSSCLanguageException(
                            "Invalid case constant: expected '" + switchedType.item + "'" +
                            ", got '" +
                            ExpressionType.fromConstant(ctx)
                            + "'",
                            ctx
                    );
                }

                final SSCParser.NegatableConstantContext ncCtx = constantOrStringLiteral.getLeft().get();
                if (ncCtx.Minus() != null) {
                    throw exception_invalidUnaryMinus(ncCtx);
                }

                final SSCParser.ConstantContext ctx = ncCtx.constant();
                if (ctx.predefinedConstant() == null
                    || ctx.predefinedConstant().Nulptr() != null
                ) {
                    throw dispatcher.getSSCLanguageException(
                            "Invalid case constant: expected '" + switchedType.item + "'" +
                            ", got '" +
                            ExpressionType.fromConstant(dispatcher, ctx)
                            + "'",
                            ctx
                    );
                }

                final boolean parsed = ctx.predefinedConstant().True_() != null;
                final int idx = parsed ? 1 : 0;
                if (boolBranches[idx]) {
                    throw dispatcher.getSSCLanguageException(
                            "Duplicate boolean branch", ctx
                    );
                }
                boolBranches[idx] = true;
                yield parsed ? "1" : "0";
            }

            case STRING -> {
                if (constantOrStringLiteral.getLeft().isPresent()) {
                    final SSCParser.NegatableConstantContext ncCtx = constantOrStringLiteral.getLeft().get();
                    if (ncCtx.constant().predefinedConstant() != null
                        && ncCtx.constant().predefinedConstant().Nulptr() != null) {
                        if (ncCtx.Minus() != null) {
                            throw exception_invalidUnaryMinus(ncCtx);
                        }
                        yield "0 /* nullptr */"; // "hash" of nullptr
                    }
                }
                if (constantOrStringLiteral.getLeft().isPresent()) {
                    throw dispatcher.getSSCLanguageException(
                            "Invalid constant (expected string)", constantOrStringLiteral.getLeft().get() // TODO
                    );
                }

                assert constantOrStringLiteral.getRight().isPresent();
                final TerminalNode strLit = constantOrStringLiteral.getRight().get();
                final String literal;
                {
                    String tmp = dispatcher.visit(strLit).expression();

                    assert tmp.charAt(0) == '"' && tmp.charAt(tmp.length() - 1) == '"';
                    tmp = tmp.substring(1, tmp.length() - 1);

                    tmp = Util.unescapeString(tmp);
                    literal = tmp;
                }
                if (alreadyParsedStrings.contains(literal)) {
                    throw dispatcher.getSSCLanguageException(
                            "Duplicate string branch", strLit
                    );
                }

                final long hash = hashString(literal);
                yield hash + " /* " + literal + " */";
            }
        };
    }

    private SSCTranspilerException exception_invalidUnaryMinus(SSCParser.NegatableConstantContext ncCtx) {
        return dispatcher.getSSCLanguageException(
                "Invalid unary '-'", ncCtx.Minus()
        );
    }

    /// Same function is in ssclib/.internal
    private long hashString(String s) {
        final byte[] bytes = s.getBytes(StandardCharsets.US_ASCII);

        long hash = 23L * (bytes.length + 1); // + 1 so that empty strings and nulls have different values
        for (final byte b : bytes) {
            hash = (hash << 4) + b;
        }

        return hash;
    }

    //    : expression ';'
    //    | compoundStatement
    private String convertExpression(
            SSCParser.SwitchExpressionResultContext ctx,
            String surroundingFunctionName,
            String returnType,
            List<LambdaVariable> captures
    ) {
        if (ctx.expression() != null) {
            final TypedExpression visitedExpression = dispatcher.visit(ctx.expression());
            final TypedExpression visitedSemi = dispatcher.visit(ctx.Semi());
            return visitedExpression.expression() + visitedSemi.expression();
        }

        final String capturesAsParams = captures
                .stream()
                .map(v -> "__attribute__((unused)) " + v.getDeclarationForLambda(false, v.getIdentifier()))
                .collect(Collectors.joining(", "));
        final String capturesAsArgs = captures
                .stream()
                .map(AbstractVariable::getIdentifier)
                .collect(Collectors.joining(", "));

        final LambdaFunction subLambda = LambdaFunction.withCaptures(
                dispatcher,
                SSCCUtil.createNameWithID("__ssc_swex_branch", surroundingFunctionName),
                surroundingFunctionName,
                returnType,
                "",
                dispatcher.visit(ctx.compoundStatement()).expression(),
                capturesAsParams,
                List.of(),
                true
        );

        dispatcher.externalDeclarations.before().add(subLambda.getHeader() + ";");
        dispatcher.externalDeclarations.after().add(subLambda.getDefinition());

        return subLambda.getName() + "( " + capturesAsArgs + " );";
    }


    // constant
    //    : IntegerConstant
    //    | FloatingConstant
    //    //|   EnumerationConstant
    //    | CharacterConstant
    //    | predefinedConstant
    private enum ExpressionType {
        INTEGRAL,
        UNSIGNED,
        CHARACTER,
        BOOL,
        STRING,
        ;

        String getParameterType() {
            return switch (this) {
                case BOOL, CHARACTER -> "int"; // characters are often ints anyway

                case INTEGRAL, STRING -> "long long"; // assume `long long` is exactly 64 bits

                case UNSIGNED -> "unsigned long long";
            };
        }

        static ExpressionType fromConstant(TerminalNode node) {
            if (node.getSymbol().getType() == SSCParser.StringLiteral) {
                return ExpressionType.STRING;
            }
            throw new IllegalArgumentException("Unknown constant type: " + node.getSymbol());
        }

        static ExpressionType fromConstant(VisitorDispatcher dispatcher, SSCParser.ConstantContext ctx) {
            if (ctx.IntegerConstant() != null) {
                if (dispatcher.visit(ctx.IntegerConstant()).expression().toLowerCase().contains("u")) {
                    return ExpressionType.UNSIGNED;
                }
                return ExpressionType.INTEGRAL;
            }
            if (ctx.FloatingConstant() != null) {
                throw dispatcher.getSSCLanguageException(
                        "Floating constants are now allowed in switch expressions", ctx.FloatingConstant()
                );
            }
            if (ctx.CharacterConstant() != null) {
                return ExpressionType.CHARACTER;
            }
            final SSCParser.PredefinedConstantContext predefCtx = ctx.predefinedConstant();
            assert predefCtx != null;
            if (predefCtx.Nulptr() != null) {
                return ExpressionType.STRING;
            }
            if (predefCtx.False_() != null || predefCtx.True_() != null) {
                return ExpressionType.BOOL;
            }

            throw new IllegalStateException("Unknown constant type: " + dispatcher.getLiteral(ctx));
        }

        public String getPassedValue(String expression) {
            return switch (this) {
                case INTEGRAL, UNSIGNED, BOOL, CHARACTER ->
                        "( " + this.getParameterType() + " ) ( " + expression + " )";

                case STRING -> "__ssc_hash_string( " + expression + " )";
            };
        }
    }
}
