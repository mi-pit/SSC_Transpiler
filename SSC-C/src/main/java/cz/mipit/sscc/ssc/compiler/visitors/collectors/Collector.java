package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.var.LiteralVariable;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructVariable;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.ssc.compiler.visitors.Visitor;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import static cz.mipit.sscc.util.SSCCUtil.findSuperstructNameInDeclarationSpecifiers;

public abstract class Collector<T extends ParserRuleContext> extends Visitor<T> {
    protected Collector(VisitorDispatcher dispatcher, Class<T> clazz) {
        super(dispatcher, clazz);
    }

    abstract public void collect(T ctx);


    protected static void collectVariables(
            VisitorDispatcher dispatcher,
            SSCParser.DeclarationSpecifiersContext declSpecsCtx,
            List<SSCParser.DeclaratorContext> declarators
    ) {
        if (declarators.isEmpty()) {
            return;
        }

        final List<SSCParser.DeclarationSpecifierContext> declSpecs = declSpecsCtx.declarationSpecifier();
        collectLiteralVariable(dispatcher, declarators, declSpecs);

        final Optional<Either<String, Typedef<SuperStruct>>> maybeEither =
                findSuperstructNameInDeclarationSpecifiers(dispatcher, declSpecs);
        if (maybeEither.isEmpty()) {
            return;
        }

        final Either<String, Typedef<SuperStruct>> ssNameOrTypedef = maybeEither.get();

        for (final SSCParser.DeclaratorContext declarator : declarators) {
            if (!declarator.directDeclarator().parameterTypeList().isEmpty()) {
                // Function declaration
                continue; // TODO: collect as a free-function ss-var and search when calling (postfix)
            }

            final Optional<SuperstructVariable> mapped = ssNameOrTypedef.map(
                    ssName -> tryCreateSuperstructVariableFromDeclarator(
                            dispatcher,
                            nonNull(
                                    dispatcher.state.getSuperstruct(ssName),
                                    () -> dispatcher.getSSCLanguageException(
                                            "No superstruct named '" + ssName + "'", declSpecsCtx
                                    )
                            ),
                            declarator
                    ),
                    typedef -> tryCreateSuperstructVariableFromDeclarator(dispatcher, typedef, declarator)
            );

            mapped.ifPresent(v ->
                    dispatcher.state.addSuperstructVariable(v, declarator)
            );
        }
    }

    private static <T> T nonNull(T obj, Supplier<SSCTranspilerException> exceptionSupplier) {
        if (obj != null) {
            return obj;
        }
        throw exceptionSupplier.get();
    }

    private static Optional<SuperstructVariable> tryCreateSuperstructVariableFromDeclarator(
            final VisitorDispatcher dispatcher,
            final SuperStruct superstruct,
            final SSCParser.DeclaratorContext declarator
    ) {
        return tryCreateSuperstructVariableFromDeclarator(dispatcher, superstruct, Pointer.none(), declarator);
    }

    private static Optional<SuperstructVariable> tryCreateSuperstructVariableFromDeclarator(
            final VisitorDispatcher dispatcher,
            final Typedef<SuperStruct> typedef,
            final SSCParser.DeclaratorContext declarator
    ) {
        return tryCreateSuperstructVariableFromDeclarator(
                dispatcher,
                typedef.getRepresentedType(),
                typedef.getPointers(),
                declarator
        );
    }

    private static Optional<SuperstructVariable> tryCreateSuperstructVariableFromDeclarator(
            final VisitorDispatcher dispatcher,
            final SuperStruct superstruct,
            final List<Pointer> pointerBase,
            final SSCParser.DeclaratorContext declarator
    ) {
        if (declarator == null) {
            return Optional.empty();
        }
        final SSCParser.DirectDeclaratorContext directDecl = declarator.directDeclarator();
        if (directDecl.Identifier() == null) {
            return Optional.empty();
        }

        final List<Pointer> declaratorPointers = Pointer.fromDeclarator(dispatcher, declarator);
        final String varName = dispatcher.visit(directDecl.Identifier()).expression();

        final SuperstructVariable ssVar = new SuperstructVariable(
                superstruct,
                Pointer.combine(pointerBase, declaratorPointers),
                varName
        );
        return Optional.of(ssVar);
    }

    protected static void collectLiteralVariable(
            final VisitorDispatcher dispatcher,
            List<SSCParser.DeclaratorContext> declarators,
            List<SSCParser.DeclarationSpecifierContext> declSpecs
    ) {
        {
            final List<SSCParser.StorageClassSpecifierContext> storageClassSpecs = declSpecs
                    .stream()
                    .map(SSCParser.DeclarationSpecifierContext::storageClassSpecifier)
                    .filter(Objects::nonNull)
                    .toList();
            if (storageClassSpecs
                        .stream()
                        .anyMatch(s -> s.Typedef() != null)
                || storageClassSpecs
                        .stream()
                        .anyMatch(s -> s.Extern() != null)
            ) {
                return;
            }
        }

        for (SSCParser.DeclaratorContext declarator : declarators) {
            final SSCParser.DirectDeclaratorContext directDeclarator = declarator.directDeclarator();
            if (!directDeclarator.parameterTypeList().isEmpty()) {
                // function
                continue;
            }

            final TerminalNode ident = SSCCUtil.getIdentifierFromDeclarator(declarator);
            final String identifier = dispatcher.visit(ident).expression();

            final List<Pointer> pointers = Pointer.fromDeclarator(dispatcher, declarator);

            final LiteralVariable var = new LiteralVariable(
                    dispatcher,
                    identifier,
                    pointers,
                    declSpecs.stream().filter(s -> s.storageClassSpecifier() == null).toList(),
                    declarator
            );

            dispatcher.state.addVariable(var, declarator);
        }
    }
}
