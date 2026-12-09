package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

import java.util.List;

public class ParameterCollector extends Collector<SSCParser.ParameterDeclarationContext> {
    public ParameterCollector(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.ParameterDeclarationContext.class);
    }

    @Override
    public void collect(SSCParser.ParameterDeclarationContext ctx) {
        if (!dispatcher.state.inAnInterface)
            _collect(ctx);
    }

    private void _collect(SSCParser.ParameterDeclarationContext ctx) {
        if (dispatcher.getCurrentFunctionName().isEmpty()) {
            return;
        }

        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.declarationSpecifiers();
        if (declSpecsCtx == null) {
            return; // empty parameter list
        }

        final SSCParser.DeclaratorContext declarator = ctx.declarator();
        if (declarator == null) {
            return;
        }

        collectVariables(dispatcher, declSpecsCtx, List.of(declarator));
    }
}
