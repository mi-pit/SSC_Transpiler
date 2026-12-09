package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Optional;

public class FunctionDefinitionConvertor extends Convertor<SSCParser.FunctionDefinitionContext> {
    public FunctionDefinitionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.FunctionDefinitionContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.FunctionDefinitionContext ctx) {
        beforeVisit(ctx);
        final TypedExpression te = dispatcher.visitSuper(ctx);
        afterVisit();

        return TypedExpression.nonSuperstruct(allowUnusedIfTemplate() + te.expression());
    }

    /**
     * Since (superstruct) templates of different specializations may not get much use
     * out of specific methods, let them go unused
     *
     * @return GCC/Clang's "attribute unused" if not in a template
     */
    private String allowUnusedIfTemplate() {
        if (!dispatcher.state.isInATemplate())
            return "";

        return "__attribute__(( unused )) ";
    }

    private void beforeVisit(final SSCParser.FunctionDefinitionContext ctx) {
        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.simpleDeclaration().declarationSpecifiers();
        if (declSpecsCtx == null) {
            throw dispatcher.getSSCLanguageException(
                    "Function has no declaration specifiers", ctx
            );
        }

        final SSCParser.ParameterTypeListContext paramsCtx = SSCCUtil.getParameterTypeListFromSimpleDeclaration(
                ctx.simpleDeclaration()
        );
        dispatcher.addParameterTypeListToInjectWithSelfReference(paramsCtx);

        final TerminalNode identifier = SSCCUtil.getIdentifierFromDeclarator(ctx.simpleDeclaration().declarator());
        assert identifier != null;

        final Optional<SuperStruct> currentSuperstruct = dispatcher.state.currentSuperstruct();

        final String unqualifiedName = dispatcher.visit(identifier).expression();
        final String qualifiedName = currentSuperstruct
                .map(ss -> ss.qualifyName(unqualifiedName))
                .orElse(unqualifiedName);

        final String prettyNameUnqualified = dispatcher.worker.getPrettyName(identifier);

        final String prettyName = currentSuperstruct
                .map(ss -> ss.prettyName() + "::" + prettyNameUnqualified)
                .orElse(prettyNameUnqualified);

        dispatcher.pushFunction(
                prettyName,
                qualifiedName,
                ctx
        );
    }

    private void afterVisit() {
        dispatcher.popFunction();
    }
}
