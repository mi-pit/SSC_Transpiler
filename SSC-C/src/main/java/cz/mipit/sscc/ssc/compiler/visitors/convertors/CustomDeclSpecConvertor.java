package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;

public class CustomDeclSpecConvertor extends Convertor<SSCParser.SuperstructMemberDeclarationSpecifierContext> {
    public CustomDeclSpecConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SuperstructMemberDeclarationSpecifierContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.SuperstructMemberDeclarationSpecifierContext ctx) {
        if (dispatcher.state.currentSuperstruct().isEmpty()) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot use '" + dispatcher.getLiteral(ctx) + "' declaration specifier outside of a superstruct",
                    ctx
            );
        }
        return dispatcher.visitSuper(ctx);
    }
}
