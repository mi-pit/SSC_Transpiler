package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.data.ss.Field;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperstructMethod;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.Util;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.concurrent.atomic.AtomicInteger;

public class SuperstructInterfaceConvertor extends Convertor<SSCParser.SuperStructInterfaceContext> {
    private static final AtomicInteger counter = new AtomicInteger();
    private final Map<String, SSCParser.SuperStructInterfaceContext> interfaceContexts = new HashMap<>();

    public SuperstructInterfaceConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.SuperStructInterfaceContext.class);
    }

    /**
     * <ol>
     *  <li> Discard `object ‹Ident› interface {}` tokens </li>
     *      <li> Register superstruct if not already </li>
     *      <li> For all functions:
     *          <ol>
     *              <li> Qualify name </li>
     *              <li> Add self-ref (if applicable) </li
     *          </ol>
     *  </li>
     * </ol>
     */
    @Override
    public TypedExpression convert(SSCParser.SuperStructInterfaceContext ctx) {
        Main.logger.printDebug("Entering Superstruct Interface");

        final String ssName = dispatcher.visit(ctx.Identifier()).expression();

        final StringJoiner externalDeclarationsJoiner = new StringJoiner(
                ";\n",
                "/* Superstruct Interface `" + ssName + "`; START */\n",
                ";\n/* Superstruct Interface `" + ssName + "`; END */\n"
        );

        if (interfaceContexts.containsKey(ssName)) {
            throw dispatcher.getSSCCallbackException(
                    "Interface of superstruct '" + ssName + "' is already defined",
                    ctx.Identifier(),
                    interfaceContexts.get(ssName).Identifier()
            );
        }

        final SuperStruct interfaceOf = getOrDefineSuperstruct(ssName, ctx);

        externalDeclarationsJoiner.add(
                /* declare the struct to be able to use it in the function declarations */
                interfaceOf.emitStructSpecifier() + "/* struct declaration */"
        );

        Main.logger.printDebug("Added a new superstruct from interface: " + ssName);

        dispatcher.state.inAnInterface = true;
        dispatcher.state.pushSuperstruct(interfaceOf, ctx);

        if (ctx.superStructInterfaceMember()
                .stream()
                .map(SSCParser.SuperStructInterfaceMemberContext::simpleDeclaration)
                .filter(Objects::nonNull)
                .map(SSCCUtil::simpleDeclarationIsFunction)
                .anyMatch(Util::not)) {
            if (interfaceOf.isComplete()) {
                throw dispatcher.getSSCCallbackException(
                        "Layout of superstruct '" + interfaceOf.name() + "' is already defined",
                        ctx,
                        interfaceOf.definitionContexts().getFirst()
                );
            }
            interfaceOf.setDefinedInInterface(ctx);
        }

        for (final SSCParser.SuperStructInterfaceMemberContext memberCtx : ctx.superStructInterfaceMember()) {
            if (memberCtx.templateHeader() != null) {
                if (!dispatcher.state.isInATemplate()) {
                    throw dispatcher.getSSCLanguageException(
                            "A template method of a non-template superstruct must be defined in-line",
                            memberCtx.templateHeader()
                    );
                }
                continue; //todo?
            }
            if (memberCtx.templateDefinition() != null) {
                interfaceOf.addTemplate(dispatcher, memberCtx.templateDefinition());
                continue;
            }
            final SSCParser.SimpleDeclarationContext simpleDecl = memberCtx.simpleDeclaration();
            if (SSCCUtil.simpleDeclarationIsFunction(simpleDecl)) {
                final String fnHeader = visitHeader(interfaceOf, simpleDecl);
                externalDeclarationsJoiner.add(
                        fnHeader + "/* function header */"
                );
                continue;
            }

            final SSCParser.DeclarationSpecifiersContext declSpecs = simpleDecl.declarationSpecifiers();
            final boolean isPrivate = SSCCUtil.declarationSpecifiersContainSSMemberSpec(
                    declSpecs.declarationSpecifier(),
                    SSCParser.SuperstructMemberDeclarationSpecifierContext::Private
            );

            final String declSpecsStr = dispatcher.visit(declSpecs).expression();

            final SSCParser.DeclaratorContext declaratorCtx = simpleDecl.declarator();
            final String declarator = dispatcher.visit(declaratorCtx).expression();
            final String identifier = dispatcher.visit(SSCCUtil.getIdentifierFromDeclarator(declaratorCtx)).expression();

            final SuperstructType ssVar = getSuperstructVariableFromDeclaration(
                    dispatcher,
                    declSpecs,
                    declaratorCtx,
                    identifier
            );

            interfaceOf.addField(
                    new Field(
                            isPrivate,
                            declSpecsStr,
                            declarator,
                            identifier,
                            ssVar,
                            declaratorCtx
                    )
            );
        }

        if (interfaceOf.isComplete()) {
            externalDeclarationsJoiner.add(
                    interfaceOf.emitStructDefinition() + ";/* struct definition */"
            );
        }

        SuperstructConvertor.registerDestructor(dispatcher, ctx.superstructDestructorSpecifier(), interfaceOf);

        dispatcher.state.popSuperstruct();
        dispatcher.state.inAnInterface = false;

        return TypedExpression.nonSuperstruct(externalDeclarationsJoiner.toString());
    }

    public static SuperstructType getSuperstructVariableFromDeclaration(
            VisitorDispatcher dispatcher,
            SSCParser.DeclarationSpecifiersContext declSpecs,
            SSCParser.DeclaratorContext declaratorCtx,
            String identifier
    ) {
        final List<SuperstructType> ssVarList = declSpecs.declarationSpecifier()
                .stream()
                .map(SSCParser.DeclarationSpecifierContext::typeSpecifier)
                .filter(Objects::nonNull)
                .map(dispatcher.worker::superstructNameFromTypeSpecifier)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .map(dispatcher.state::getSuperstruct)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .map(ss -> SuperstructType.variable(
                        ss,
                        Pointer.fromDeclarator(dispatcher, declaratorCtx),
                        identifier
                ))
                .toList();

        if (ssVarList.size() > 1)
            throw new AssertionError(dispatcher.getLiteral(declSpecs) + " " + dispatcher.getLiteral(declaratorCtx));

        return ssVarList.isEmpty() ? null : ssVarList.getFirst();
    }

    private String visitHeader(
            final SuperStruct interfaceOf,
            final SSCParser.SimpleDeclarationContext declCtx
    ) {
        final SSCParser.ParameterTypeListContext paramTypeListCtx =
                SSCCUtil.getParameterTypeListFromSimpleDeclaration(declCtx);
        dispatcher.addParameterTypeListToInjectWithSelfReference(paramTypeListCtx);

        final TerminalNode identifier = SSCCUtil.getIdentifierFromDeclarator(declCtx.declarator());
        final String unqualifiedName = dispatcher.visit(identifier).expression();

        dispatcher.pushFunction(
                "<function interface (" + counter.getAndIncrement() + ")>: '" + unqualifiedName + "'",
                null,
                null
        );
        final String s = dispatcher.visit(declCtx).expression();
        dispatcher.popFunction();

        final SuperstructMethod fn = SuperstructMethod.header(
                FunctionSSCData.fromDeclarationSpecifiers(
                        declCtx.declarationSpecifiers().declarationSpecifier()
                ),
                unqualifiedName,
                s,
                dispatcher,
                declCtx
        );

        interfaceOf.declareMethod(fn);

        return s;
    }

    private SuperStruct getOrDefineSuperstruct(String ssName, SSCParser.SuperStructInterfaceContext ctx) {
        final Optional<SuperStruct> interfaceOf = dispatcher.state.getSuperstruct(ssName);
        if (interfaceOf.isPresent()) {
            return interfaceOf.get();
        }

        final SuperStruct newSS = new SuperStruct(
                ssName,
                dispatcher.worker.getPrettyName(ssName)
        );
        interfaceContexts.put(ssName, ctx);
        return newSS;
    }
}
