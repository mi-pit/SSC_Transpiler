package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.ParserRuleContext;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class DeclarationCollector extends Collector<SSCParser.DeclarationContext> {
    public DeclarationCollector(final VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.DeclarationContext.class);
    }

    @Override
    public void collect(SSCParser.DeclarationContext ctx) {
        if (ctx.staticAssertDeclaration() != null) {
            assert ctx.declarationSpecifiers() == null;
            return;
        }
        assert ctx.declarationSpecifiers() != null;
        final var declSpecsLs = ctx.declarationSpecifiers().declarationSpecifier();
        assert declSpecsLs != null;

        final boolean isTypedef = declSpecsLs
                .stream()
                .anyMatch(declSpec ->
                        declSpec.storageClassSpecifier() != null && declSpec.storageClassSpecifier().Typedef() != null
                );

        if (isTypedef) {
            collectTypedefs(dispatcher, ctx, declSpecsLs);
        } else {
            collectVariablesFromDeclaration(dispatcher, ctx);
        }
    }

    private static void collectTypedefs(
            final VisitorDispatcher dispatcher,
            final SSCParser.DeclarationContext ctx,
            final List<SSCParser.DeclarationSpecifierContext> declSpecsLs
    ) {
        final SSCParser.InitDeclaratorListContext initDeclListCtx = ctx.initDeclaratorList();
        if (initDeclListCtx == null) {
            /* e.g.
             * typedef __builtin_va_list __darwin_va_list;
             * typedef __darwin_va_list va_list;
             * typedef __builtin_va_list va_list;
             */
            return;
        }

        final List<SSCParser.DeclaratorContext> declaratorsList = initDeclListCtx
                .initDeclarator()
                .stream()
                .map(SSCParser.InitDeclaratorContext::declarator)
                .toList();

        final List<String> ssSpecs = declSpecsLs
                .stream()
                .map(SSCParser.DeclarationSpecifierContext::typeSpecifier)
                .filter(Objects::nonNull)
                .map(type -> SSCCUtil.superstructNameFromTypeSpecifier(dispatcher, type))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .toList();

        collectLiteralVariable(dispatcher, declaratorsList, declSpecsLs);
        if (ssSpecs.isEmpty()) {
            return;
        }

        if (ssSpecs.size() > 1) {
            throw dispatcher.getSSCLanguageException("Multiple superstruct types found in typedef", ctx);
        }

        final String ssName = ssSpecs.getFirst();
        final SuperStruct ss = dispatcher.state
                .getSuperstruct(ssName)
                .orElseThrow(() -> dispatcher.getSSCLanguageException(
                        "Unknown superstruct type 'object " + ssName + "'",
                        declSpecsLs
                                .stream()
                                .filter(declSpec -> declSpec.typeSpecifier() != null)
                                .map(a -> (ParserRuleContext) a)
                                .findFirst()
                                .orElse(ctx)
                ));

        for (final SSCParser.DeclaratorContext typedefDeclarator : declaratorsList) {
            final String typedeffedName = dispatcher.visit(typedefDeclarator.directDeclarator().Identifier()).expression();

            final Typedef<SuperStruct> typedef = new Typedef<>(
                    typedeffedName,
                    Pointer.fromDeclarator(dispatcher, typedefDeclarator),
                    ss
            );

            dispatcher.state.addSuperstructTypedef(typedef, typedefDeclarator);
            Main.logger.printDebug("Added typedef '" + typedeffedName + "' for superstruct '" + ssName + "'");
        }
    }

    private static void collectVariablesFromDeclaration(
            final VisitorDispatcher dispatcher,
            final SSCParser.DeclarationContext ctx
    ) {
        if (ctx.initDeclaratorList() == null) {
            // e.g. `int;` | `struct { ... };`
            return;
        }

        final SSCParser.DeclarationSpecifiersContext declSpecs = ctx.declarationSpecifiers();
        if (declSpecs == null) {
            throw dispatcher.getSSCLanguageException(
                    "No declaration specifiers in declaration", ctx
            );
        }

        // initDeclarator
        //      : declarator ('=' initializer)?
        // initializer
        //      : assignmentExpression
        //      | '{' initializerList ','? '}'
        //      | '{' '}'
        final List<SSCParser.DeclaratorContext> declarators = ctx
                .initDeclaratorList()
                .initDeclarator()
                .stream()
                .map(SSCParser.InitDeclaratorContext::declarator)
                .toList();

        collectVariables(dispatcher, declSpecs, declarators);
    }
}
