package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;

import static cz.mipit.sscc.util.SSCCUtil.findSuperstructNameInDeclarationSpecifiers;

public class DeclarationConvertor extends Convertor<SSCParser.DeclarationContext> {
    public DeclarationConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.DeclarationContext.class);
    }

    @Override
    public String convert(SSCParser.DeclarationContext ctx) {
        final String visitedSuper = dispatcher.visitNonSSC(ctx);
        addAutomaticDeallocation(ctx);
        return visitedSuper;
    }

    // declarationSpecifiers initDeclaratorList? ';'
    private void addAutomaticDeallocation(
            final SSCParser.DeclarationContext ctx
    ) {
        if (dispatcher.getCurrentFunctionName() == null) {
            return;
        }

        final SSCParser.InitDeclaratorListContext initDeclListCtx = ctx.initDeclaratorList();
        final SSCParser.DeclarationSpecifiersContext declSpecsCtx = ctx.declarationSpecifiers();
        if (declSpecsCtx == null || initDeclListCtx == null) {
            return;
        }

        TerminalNode manualNode = null;
        SuperStruct ss = null;
        SSCParser.DeclarationSpecifierContext ssDeclSpec = null;

        final List<SSCParser.DeclarationSpecifierContext> declSpecLs = declSpecsCtx.declarationSpecifier();
        for (final SSCParser.DeclarationSpecifierContext declSpecCtx : declSpecLs) {
            if (declSpecCtx.storageClassSpecifier() != null && declSpecCtx.storageClassSpecifier().Typedef() != null) {
                return;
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
            return;
        }
        assert ss != null;
        assert manualNode == null;
        assert ssDeclSpec != null;

        final Optional<SuperstructMethod> maybeDestructor = ss.getDestructor();
        if (maybeDestructor.isEmpty()) {
            return;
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

        final String destructorWrapperName = createDestructorWrapper(qualifiedDestructorName, ss);

        final String cleanupAttr = String.format("__attribute__(( cleanup( %s ) ))", destructorWrapperName);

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
            assert Pointer.fromDeclarator(dispatcher, declaratorCtx).size() == nPointers;
            final String declaration = String.format("%s %s *%s = %s%s;",
                    cleanupAttr,
                    declSpecs,
                    getDeclaratorRenamedWithNoPointers(dispatcher, declaratorCtx, newIdentifier),
                    nPointers >= 1
                            ? "*".repeat(nPointers - 1)
                            : "&",
                    oldIdentifier
            );
            dispatcher.addBlockItemToEmitAfter(declaration);

            dispatcher.removeTerminalReplacement(oldIdentifierNode);
        }
    }

    private String createDestructorWrapper(
            final String qualifiedDestructorName,
            final SuperStruct ss
    ) {
        final String wrapperName = SSCCUtil.createNameWithID("__ssc_destructor_wrapper");

        final String funcHeader = String.format("void %s( void *param )", wrapperName);

        dispatcher.addExternalDeclarationToEmitBefore(funcHeader + ";\n");

        final String definition = String.format(
                """
                        %s {
                            void **vpp = param;
                            void *vp = *vpp;
                            %s *_obj = vp;
                            %s( _obj );
                        }
                        """,
                funcHeader,
                ss.emitStructSpecifier(),
                qualifiedDestructorName
        );
        dispatcher.addExternalDeclarationToEmitAfter(definition);

        return wrapperName;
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
