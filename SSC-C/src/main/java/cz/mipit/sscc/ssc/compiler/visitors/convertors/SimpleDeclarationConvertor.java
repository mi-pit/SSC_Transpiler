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
            // only change functions
            return dispatcher.visitSuper(ctx);
        }

        final String decl = allowUnusedIfTemplate(ctx) + convertFunction(ctx);
        return TypedExpression.nonSuperstruct(decl);
    }

    /**
     * Since (superstruct) templates of different specializations may not get much use
     * out of specific methods, let them go unused
     *
     * @return GCC/Clang's "attribute unused" if not in a template
     */
    private String allowUnusedIfTemplate(SSCParser.SimpleDeclarationContext ctx) {
        if (!dispatcher.state.isInATemplate()) {
            return "";
        }

        final StringBuilder sb = new StringBuilder();
        sb.append("__attribute__(( unused )) ");

        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.declarationSpecifiers();
        if (
                declSpecsCtx != null
                && !SSCCUtil.declarationSpecifiersContainStorageClass(
                        declSpecsCtx.declarationSpecifier(),
                        SSCParser.StorageClassSpecifierContext::Static
                )
        ) {
            sb.append("static ");
        }

        return sb.toString();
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
