package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.data.ss.Field;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.TerminalNode;

public class SuperstructMemberConvertor extends Convertor<SSCParser.SuperStructMemberContext> {
    public SuperstructMemberConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SuperStructMemberContext.class);
    }

    // declaration | functionDefinition
    @Override
    public TypedExpression convert(SSCParser.SuperStructMemberContext ctx) {
        assert dispatcher.state.currentSuperstruct().isPresent();

        final SuperStruct superstruct = dispatcher.state.currentSuperstruct().get();

        if (ctx.templateDefinition() != null) {
            processTemplate(ctx.templateDefinition(), superstruct);
        } else if (ctx.declaration() != null) {
            processDeclaration(ctx, ctx.declaration(), superstruct);
        } else {
            processFunction(ctx.functionDefinition(), superstruct);
        }

        return TypedExpression.empty();
    }


    private void processTemplate(
            SSCParser.TemplateDefinitionContext templateDefinition,
            SuperStruct superstruct
    ) {
        superstruct.addTemplate(dispatcher, templateDefinition);
    }

    private void processFunction(
            SSCParser.FunctionDefinitionContext functionCtx,
            SuperStruct superstruct
    ) {
        if (functionCtx.simpleDeclaration().declarationSpecifiers() == null) {
            throw dispatcher.getSSCLanguageException(
                    "Function definition has no declaration specifiers",
                    functionCtx
            );
        }

        assert functionCtx != null;
        final TerminalNode identifier = SSCCUtil.getIdentifierFromDeclarator(functionCtx.simpleDeclaration().declarator());
        assert identifier != null;

        final String name = dispatcher.visit(identifier).expression();

        final SuperstructMethod fn = SuperstructMethod.definition(
                dispatcher,
                FunctionSSCData.fromDeclarationSpecifiers(
                        functionCtx.simpleDeclaration().declarationSpecifiers().declarationSpecifier()
                ),
                name,
                functionCtx
        );

        superstruct.defineMethod(fn);
    }

    private void processDeclaration(
            SSCParser.SuperStructMemberContext ctx,
            SSCParser.DeclarationContext declarationCtx,
            SuperStruct superstruct
    ) {
        if (declarationCtx.attributeDeclaration() != null) {
            throw dispatcher.getSSCLanguageException(
                    "May not declare attributes here", declarationCtx.attributeDeclaration()
            );
        }

        if (declarationCtx.staticAssertDeclaration() != null) {
            final String s = dispatcher.visitChildren(ctx).expression();
            dispatcher.externalDeclarations.after().add(s);
            return;
        }

        // declarationSpecifiers initDeclaratorList? ';'
        final SSCParser.DeclarationSpecifiersContext declSpecs = declarationCtx.declarationSpecifiers();
        final boolean isPrivate = SSCCUtil.declarationSpecifiersContainSSMemberSpec(
                declSpecs.declarationSpecifier(),
                SSCParser.SuperstructMemberDeclarationSpecifierContext::Private
        );

        if (declarationCtx.initDeclaratorList() == null) {
            throw dispatcher.getSSCLanguageException(
                    "Declaration does not declare a field", declarationCtx
            );
        }

        final String declarationSpecifiers = dispatcher.visit(declSpecs).expression();

        // initDeclarator (',' initDeclarator)*
        for (SSCParser.InitDeclaratorContext initDeclaratorCtx : declarationCtx.initDeclaratorList().initDeclarator()) {
            final SSCParser.DeclaratorContext declaratorCtx = initDeclaratorCtx.declarator();
            final String declarator = dispatcher.visit(declaratorCtx).expression();
            final String ident = dispatcher.visit(SSCCUtil.getIdentifierFromDeclarator(declaratorCtx)).expression();
            final SuperstructType ssVar = SuperstructInterfaceConvertor.getSuperstructVariableFromDeclaration(
                    dispatcher,
                    declSpecs,
                    declaratorCtx,
                    ident
            );
            superstruct.addField(
                    new Field(
                            isPrivate,
                            declarationSpecifiers,
                            declarator,
                            ident,
                            ssVar,
                            declaratorCtx
                    )
            );
        }
    }
}
