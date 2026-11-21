package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;

import static cz.mipit.sscc.util.SSCCUtil.findSuperstructNameInDeclarationSpecifiers;
import static java.util.Optional.empty;

public class DeclarationConvertor extends Convertor<SSCParser.DeclarationContext> {
    public DeclarationConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.DeclarationContext.class);
    }

    @Override
    public String convert(SSCParser.DeclarationContext ctx) {
        final String visitedSuper = dispatcher.visitNonSSC(ctx);
        return addAutomaticDeallocation(ctx, visitedSuper)
                .orElse(visitedSuper);
    }

    // declarationSpecifiers initDeclaratorList? ';'
    private Optional<String> addAutomaticDeallocation(
            final SSCParser.DeclarationContext ctx,
            final String visitedSuper
    ) {
        if (dispatcher.getCurrentFunctionName() == null) {
            return empty();
        }

        final SSCParser.InitDeclaratorListContext initDeclListCtx = ctx.initDeclaratorList();
        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.declarationSpecifiers();
        if (declSpecsCtx == null || initDeclListCtx == null) {
            return empty();
        }

        TerminalNode manualNode = null;
        SuperStruct ss = null;
        SSCParser.DeclarationSpecifierContext ssDeclSpec = null;

        final List<SSCParser.DeclarationSpecifierContext> declSpecLs = declSpecsCtx.declarationSpecifier();
        for (final SSCParser.DeclarationSpecifierContext declSpecCtx : declSpecLs) {
            if (declSpecCtx.storageClassSpecifier() != null && declSpecCtx.storageClassSpecifier().Typedef() != null) {
                return empty();
            }

            if (declSpecCtx.Manual() != null) {
                manualNode = declSpecCtx.Manual();
                continue;
            }
            if (ss != null) {
                continue;
            }

            final Optional<Either<String, Typedef<SuperStruct>>> maybeEither =
                    findSuperstructNameInDeclarationSpecifiers(dispatcher, declSpecLs);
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
            return empty();
        }
        assert ss != null;
        assert manualNode == null;
        assert ssDeclSpec != null;

        final Optional<SuperstructMethod> maybeDestructor = ss.getDestructor();
        if (maybeDestructor.isEmpty()) {
            return empty();
        }
        final SuperstructMethod destructor = maybeDestructor.get();
        final String unqual = destructor.name();
        final String qualifiedDestructorName = ss.qualifyName(unqual);


        // declarator ('=' initializer)?
        final List<SSCParser.DeclaratorContext> declarators = initDeclListCtx
                .initDeclarator()
                .stream()
                .map(SSCParser.InitDeclaratorContext::declarator)
                .toList();

        final String declSpecs = dispatcher.visit(declSpecsCtx);

        final String cleanupAttr = String.format("__attribute__(( cleanup( %s ) ))", qualifiedDestructorName);

        final StringBuilder visitedSuperBuilder = new StringBuilder(visitedSuper);

        boolean hasPointers = false;
        boolean hasLocals = false;

        // (gnuAttribute? pointer declarationSpecifiers?)* (gnuAttribute* directDeclarator gccDeclaratorExtension*)
        for (final SSCParser.DeclaratorContext declaratorCtx : declarators) {
            if (SSCCUtil.declaratorIsFunction(declaratorCtx)) {
                throw dispatcher.getSSCCallbackException(
                        "Destructor can only be applied to variables",
                        declaratorCtx,
                        declarators.get(declarators.indexOf(declaratorCtx) - 1)
                );
            }

            final TerminalNode oldIdentifierNode = SSCCUtil.getIdentifierFromDeclarator(declaratorCtx);
            final String oldIdentifier = dispatcher.visit(oldIdentifierNode);
            final String newIdentifier = SSCCUtil.createNameWithID(
                    "__ssc_cleanup_var__" + oldIdentifier, dispatcher.getCurrentFunctionName()
            );

            dispatcher.addTerminalReplacement(
                    oldIdentifierNode,
                    newIdentifier
            );

            final int nPointers = Pointer.getPointerLevelFromDeclarator(declaratorCtx);
            try {
                if (nPointers > 0) {
                    if (hasLocals) {
                        throw getLocalAndPointerMixingException(declaratorCtx, declarators);
                    }

                    assert Pointer.fromDeclarator(dispatcher, declaratorCtx).size() == nPointers;
                    final String declaration = String.format("%s %s %s = %s%s;",
                            cleanupAttr,
                            declSpecs,
                            getDeclaratorRenamedWithNoPointers(dispatcher, declaratorCtx, newIdentifier),
                            "*".repeat(nPointers),
                            oldIdentifier
                    );
                    dispatcher.addBlockItemToEmitAfter(declaration);
                    hasPointers = true;
                    continue;
                }

                // if the variable is not a pointer to an object, attr cleanup throws a tantrum (double free):
                //  test(35532,0x20b208800) malloc: *** error for object 0x85f400000: pointer being freed was not allocated
                // and removing this entirely leads to memory leaks
                if (hasPointers) {
                    throw getLocalAndPointerMixingException(declaratorCtx, declarators);
                }

                final String woIndent = visitedSuper.stripLeading();
                final int nIndents = visitedSuper.length() - woIndent.length();
                final String newIndent = " ".repeat(nIndents);
                visitedSuperBuilder.insert(0, newIndent + cleanupAttr + " ");
                break;
            } finally {
                dispatcher.removeTerminalReplacement(oldIdentifierNode);
            }
        }
        return Optional.of(visitedSuperBuilder.toString());
    }

    private SSCTranspilerException getLocalAndPointerMixingException(SSCParser.DeclaratorContext declaratorCtx, List<SSCParser.DeclaratorContext> declarators) {
        return dispatcher.getSSCCallbackException(
                "Cannot mix local and pointer declarations for cleanup",
                declaratorCtx,
                declarators.get(declarators.indexOf(declaratorCtx) - 1)
        );
    }

    public static String getDeclaratorRenamedWithNoPointers(
            final VisitorDispatcher dispatcher,
            final SSCParser.DeclaratorContext declarator,
            final String newIdentifier
    ) {
        final StringJoiner joiner = new StringJoiner(" ");

        loop:
        for (final ParseTree child : declarator.children) {
            switch (child) {
                case null:
                    throw new AssertionError();

                case SSCParser.DirectDeclaratorContext directDeclarator:
                    final String got = SSCCUtil.renameDeclarator(
                            dispatcher,
                            SSCCUtil.getIdentifierFromDeclarator(declarator),
                            directDeclarator,
                            newIdentifier
                    );
                    joiner.add(got);
                    break loop;

                case SSCParser.PointerContext ignored:
                    continue;

                default:
                    break;
            }

            joiner.add(
                    dispatcher.visit(child)
            );
        }

        return joiner.toString();
    }
}
