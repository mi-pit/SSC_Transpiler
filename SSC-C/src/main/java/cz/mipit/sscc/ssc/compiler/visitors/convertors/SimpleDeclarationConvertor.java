package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.TerminalNode;

import static cz.mipit.sscc.util.SSCCUtil.simpleDeclarationIsFunction;

public class SimpleDeclarationConvertor extends Convertor<SSCParser.SimpleDeclarationContext> {
    public SimpleDeclarationConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SimpleDeclarationContext.class);
    }

    // attributeSpecifierSequence? declarationSpecifiers? declarator
    @Override
    public TypedExpression convert(SSCParser.SimpleDeclarationContext ctx) {
        if (!simpleDeclarationIsFunction(ctx)) {
            // only convert functions
            return dispatcher.visitSuper(ctx);
        }

        final String tmplStatic = dispatcher.state.isInATemplate() ? "static " : "";
        final String converted = convertFunction(ctx);

        return TypedExpression.nonSuperstruct(tmplStatic + converted);
    }

    private String convertFunction(SSCParser.SimpleDeclarationContext ctx) {
        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.declarationSpecifiers();
        if (declSpecsCtx == null) {
            throw dispatcher.getSSCLanguageException(
                    "Function has no declaration specifiers", ctx
            );
        }
        final TerminalNode identifier = SSCCUtil.getIdentifierFromDeclarator(ctx.declarator());
        assert identifier != null;

        final String unqualifiedName = dispatcher.visit(identifier).expression();
        final String qualifiedName = dispatcher.state
                .currentSuperstruct()
                .map(ss -> ss.qualifyName(unqualifiedName))
                .orElse(unqualifiedName);

        dispatcher.addTerminalReplacement(identifier, qualifiedName);

        final FunctionSSCData currentFunctionSSCData = FunctionSSCData.fromDeclarationSpecifiers(declSpecsCtx.declarationSpecifier());
        dispatcher.state.pushCurrentFunctionSSCData(currentFunctionSSCData);

        final String ret = dispatcher.visitChildren(ctx).expression();

        dispatcher.removeTerminalReplacement(identifier);
        dispatcher.state.popCurrentFunctionSSCData();

        return ret;
    }
}
