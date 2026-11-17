package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

import java.util.List;

class ParameterCollector extends AbstractCollector<SSCParser.ParameterDeclarationContext> {
    public ParameterCollector(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.ParameterDeclarationContext.class);
    }

    @Override
    public void collect(SSCParser.ParameterDeclarationContext ctx) {
        if (!dispatcher.state.inAnInterface)
            _collect(ctx);
    }

    private void _collect(SSCParser.ParameterDeclarationContext ctx) {
        if (dispatcher.getCurrentFunctionName() == null) {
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

        AbstractCollector.collectVariables(dispatcher, declSpecsCtx, List.of(declarator));
    }
}
