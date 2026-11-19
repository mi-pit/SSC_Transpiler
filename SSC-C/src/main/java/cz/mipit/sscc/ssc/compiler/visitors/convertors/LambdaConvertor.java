package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.lambda.LambdaFunction;
import cz.mipit.sscc.ssc.compiler.data.var.LambdaVariable;
import cz.mipit.sscc.ssc.compiler.visitors.CompilerState;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static cz.mipit.sscc.util.SSCCUtil.createTypedef;

public class LambdaConvertor extends Convertor<SSCParser.LambdaFunctionContext> {
    public LambdaConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.LambdaFunctionContext.class);
    }

    @Override
    public String convert(SSCParser.LambdaFunctionContext ctx) {
        final String surroundingFunctionName = Optional.ofNullable(dispatcher.getCurrentFunctionName())
                .map(CompilerState.FunctionName::canonical)
                .orElse("global");
        final String lambdaName = SSCCUtil.createNameWithID("__ssc_lambda", surroundingFunctionName);

        dispatcher.pushFunction(
                "lambda \"" + lambdaName + ", defined in " + surroundingFunctionName + "\"",
                lambdaName,
                null
        );

        final List<TerminalNode> captureIdentifiers = Optional.ofNullable(ctx.identifierList())
                .map(SSCParser.IdentifierListContext::Identifier)
                .map(ls ->
                        ls
                                .stream()
                                .toList()
                )
                .orElse(Collections.emptyList());

        final List<LambdaVariable> captures = new ArrayList<>();
        for (final TerminalNode captureIdentifier : captureIdentifiers) {
            final String identifier = dispatcher.visit(captureIdentifier);
            final LambdaVariable var = dispatcher.state.getLiteralVariable(identifier);
            if (var == null) {
                throw dispatcher.getSSCLanguageException(
                        "No variable named '" + captureIdentifier + "' is in scope",
                        captureIdentifier
                );
            }
            captures.add(var);
        }

        final SSCParser.TypeNameContext typeName = ctx.typeName();

        final String typedefIdentifier = createTypedef(
                dispatcher,
                "__ssc_lambda_type",
                surroundingFunctionName,
                typeName
        );

        final String parameters = dispatcher.visit(ctx.parameterTypeList());

        final String lambdaAttributes = ctx.lambdaAttributes() != null
                ? dispatcher.visit(ctx.lambdaAttributes())
                : "";

        final LambdaFunction lambda = LambdaFunction.withCaptures(
                dispatcher,
                lambdaName,
                surroundingFunctionName,
                typedefIdentifier,
                lambdaAttributes,
                dispatcher.visit(ctx.functionBody()),
                parameters,
                captures,
                false
        );

        dispatcher.popFunction();
        dispatcher.addExternalDeclarationToEmitBefore(lambda.getDefinition());

        return lambda.getName();
    }
}
