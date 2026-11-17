package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;
import java.util.Optional;

public class DeclarationConvertor extends AbstractConvertor<SSCParser.DeclarationContext> {
    public DeclarationConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.DeclarationContext.class);
    }

    @Override
    public String convert(SSCParser.DeclarationContext ctx) {
        final SSCParser.InitDeclaratorListContext initDeclListCtx = ctx.initDeclaratorList();
        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.declarationSpecifiers();
        final String visitedSuper = dispatcher.visitSuper(ctx);
        if (declSpecsCtx == null || initDeclListCtx == null) {
            return visitedSuper;
        }

        TerminalNode manualNode = null;
        SuperStruct ss = null;
        ParseTree ssDeclSpec = null;

        final List<SSCParser.DeclarationSpecifierContext> declSpecLs = declSpecsCtx.declarationSpecifier();
        for (final SSCParser.DeclarationSpecifierContext declSpecCtx : declSpecLs) {
            if (declSpecCtx.storageClassSpecifier() != null && declSpecCtx.storageClassSpecifier().Typedef() != null) {
                return visitedSuper; // whole thing is a typedef
            }

            if (declSpecCtx.Manual() != null) {
                manualNode = declSpecCtx.Manual();
                continue;
            }
            if (ss != null) {
                continue;
            }

            final Optional<Either<String, Typedef<SuperStruct>>> maybeEither =
                    SSCCUtil.findSSNameInDeclSpecs(dispatcher, declSpecLs);
            if (maybeEither.isEmpty()) {
                continue;
            }

            final Either<String, Typedef<SuperStruct>> either = maybeEither.get();
            ss = either.map(
                    dispatcher.state::getSuperstruct,
                    Typedef::getRepresentedType
            );
            ssDeclSpec = declSpecCtx;
        }

        if (manualNode != null && ss == null) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot use " + dispatcher.getLiteral(manualNode) + " for non-superstruct variables",
                    manualNode
            );
        }

        if (ss == null || manualNode != null) {
            return visitedSuper;
        }
        assert ss != null;
        assert manualNode == null;
        assert ssDeclSpec != null;

        final Optional<SuperstructMethod> maybeDestructor = ss.getDestructor();
        if (maybeDestructor.isEmpty()) {
//            throw dispatcher.getSSCLanguageException(
//                    "No destructor set for superstruct '" + ss.prettyName() + "'",
//                    ssDeclSpec
//            );
            return visitedSuper;
        }
        final SuperstructMethod destructor = maybeDestructor.get();
        final String unqual = destructor.name();
        final String qualified = ss.qualifyName(unqual);

        return "__attribute__(( cleanup( %s ) ))".formatted(qualified) + visitedSuper;
    }
}
