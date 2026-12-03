package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;

import static cz.mipit.sscc.util.SSCCUtil.findSuperstructNameInDeclarationSpecifiers;

public class DeclarationConvertor extends Convertor<SSCParser.DeclarationContext> {
    private final Set<String> superstructForWhichDestructorWrappersAreAlreadyEmitted = new HashSet<>();

    public DeclarationConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.DeclarationContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.DeclarationContext ctx) {
        final TypedExpression visitedSuper = dispatcher.visitSuper(ctx);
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
            if (declSpecCtx.storageClassSpecifier() != null
                && declSpecCtx.storageClassSpecifier().Auto() == null) {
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
                    name -> dispatcher.state
                            .getSuperstruct(name)
                            .orElseThrow(() -> dispatcher.getSSCLanguageException(
                                    // this exception currently doesn't ever get thrown bc parser doesn't
                                    // recognize undeclared superstructs as a type-specifier
                                    "Variable has undeclared superstruct type '" + name + "'",
                                    ctx
                            )),
                    Typedef::getRepresentedType
            );
            ssDeclSpec = declSpecCtx;
        }

        if (manualNode != null && ss == null) {
            if (!dispatcher.state.isInATemplate()) {
                dispatcher.warn(
                        "'" + dispatcher.getLiteral(manualNode) + "' has no effect on non-superstruct variables",
                        List.of(manualNode)
                );
            } else {
                Main.logger.printDebug("");
            }
            return;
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

        final String declSpecs = dispatcher.visit(declSpecsCtx).expression();

        if (declarators.stream().allMatch(SSCCUtil::declaratorIsFunction)) {
            return;
        }

        final String destructorWrapperName = createDestructorWrapper(qualifiedDestructorName, ss);
        final String cleanupAttr = String.format("__attribute__(( cleanup( %s ) ))", destructorWrapperName);

        // (gnuAttribute? pointer declarationSpecifiers?)* (gnuAttribute* directDeclarator gccDeclaratorExtension*)
        for (final SSCParser.DeclaratorContext declaratorCtx : declarators) {
            if (SSCCUtil.declaratorIsFunction(declaratorCtx)) {
                continue;
            }

            final TerminalNode oldIdentifierNode = SSCCUtil.getIdentifierFromDeclarator(declaratorCtx);
            final String oldIdentifier = dispatcher.visit(oldIdentifierNode).expression();
            final String newIdentifier = SSCCUtil.createNameWithID(
                    "__ssc_cleanup_var__" + oldIdentifier, dispatcher.getCurrentFunctionName()
            );

            dispatcher.addTerminalReplacement(
                    oldIdentifierNode,
                    newIdentifier
            );

            final int nPointers = Pointer.getPointerLevelFromDeclarator(declaratorCtx);
            assert Pointer.fromDeclarator(dispatcher, declaratorCtx).size() == nPointers;
            final String declaration = String.format(
                    "%s %s *%s = %s%s;\n",
                    cleanupAttr,
                    declSpecs,
                    getDeclaratorRenamedWithNoPointers(dispatcher, declaratorCtx, newIdentifier),
                    nPointers >= 1
                            ? "*".repeat(nPointers - 1)
                            : "&",
                    oldIdentifier
            );
            dispatcher.blockItems.after().add(declaration);

            dispatcher.removeTerminalReplacement(oldIdentifierNode);
        }
    }

    private String createDestructorWrapper(
            final String qualifiedDestructorName,
            final SuperStruct ss
    ) {
        final String wrapperName = "__ssc_destructor_wrapper_" + qualifiedDestructorName + ss.name();
        if (superstructForWhichDestructorWrappersAreAlreadyEmitted.contains(ss.name())) {
            return wrapperName;
        }

        final String funcHeader = String.format("static inline void %s( void *param )", wrapperName);

        dispatcher.externalDeclarations.before().add(funcHeader + ";\n");

        final String structSpecifier = ss.emitStructSpecifier();
        final String definition = String.format(
                """
                        %s {
                            %s *_obj = *(%s **)param;
                            if ( _obj == nullptr )
                                return;
                            %s( _obj );
                        }
                        """,
                funcHeader,
                structSpecifier,
                structSpecifier,
                qualifiedDestructorName
        );
        dispatcher.externalDeclarations.after().add(definition);

        superstructForWhichDestructorWrappersAreAlreadyEmitted.add(ss.name());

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
                    dispatcher.visit(child).expression()
            );
        }

        return joiner.toString();
    }
}
