package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.ArraySuperstruct;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.collection.Enumerated;
import cz.mipit.sscc.util.collection.Enumerator;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class TemplateDispatchConvertor extends Convertor<SSCParser.TemplateDispatchContext> {
    private static class Data {
        private Optional<SuperstructType> superstructType = Optional.empty();
        private final Set<SSCParser.TemplateDefinitionContext> emitted = new HashSet<>();
    }

    private final Map<String, Data> alreadyEmitted = new HashMap<>();
    private final Map<String, SuperStruct> emittedSpecialSuperstructs = new HashMap<>();

    public TemplateDispatchConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.TemplateDispatchContext.class);
    }

    // Called `func<t1, t2>` or Superstruct<T>
    @Override
    public TypedExpression convert(SSCParser.TemplateDispatchContext ctx) {
        Main.logger.printDebug(() -> "Converting template dispatch: " + dispatcher.getLiteral(ctx));
        final List<SSCParser.TypeArgumentContext> typeArgs = ctx.templateDispatchTypeArguments().typeArgument();

        final List<String> typeArgumentsAsShorthands = getTypeArgumentsAsShorthands(dispatcher, typeArgs);

        final String nameRaw = dispatcher.getLiteral(ctx.Identifier());
        Main.logger.printDebug(() -> "\tRaw name: " + nameRaw);

        if (ArraySuperstruct.isTypeOf(nameRaw)) {
            final List<String> typeArgumentsVisited = typeArgs
                    .stream()
                    .map(dispatcher::visit)
                    .map(TypedExpression::expression)
                    .toList();
            return TypedExpression.nonSuperstruct(processArraySuperstructDispatch(
                    ctx,
                    typeArgumentsVisited
            ));
        }

        final String nameUnqualifiedMangled = mangleFunctionName(nameRaw);
        Main.logger.printDebug(() -> "\tUnqualified but mangled name: " + nameUnqualifiedMangled);
        final String nameTypeResolved = typeSpecifyTemplateName(
                nameUnqualifiedMangled,
                typeArgumentsAsShorthands
        );
        Main.logger.printDebug(() -> "\tResolved template call name: " + nameTypeResolved);

        final Template tmpl = dispatcher.state.templates().get(nameRaw);
        if (tmpl == null) {
            Main.logger.printDebug(() -> "\t\tTemplate '" + nameRaw + "' not found");
            throw dispatcher.getSSCLanguageException(
                    "Unknown template '" + nameRaw
                    + "<" + ctx.templateDispatchTypeArguments().typeArgument().size() + ">'", ctx
            );
        }
        Main.logger.printDebug(() -> "\t\tTemplate found");

        final Data currentData;

        if (alreadyEmitted.containsKey(nameTypeResolved)) {
            currentData = alreadyEmitted.get(nameTypeResolved);
            if (currentData.emitted.containsAll(tmpl.contexts())) {
                Main.logger.printDebug("\tAlready emitted template '" + nameTypeResolved + "'; no need to re-emit.");
                return TypedExpression.maybeSuperstruct(
                        nameTypeResolved,
                        alreadyEmitted.get(nameTypeResolved).superstructType
                );
            }
        } else {
            currentData = new Data();
            alreadyEmitted.put(nameTypeResolved, currentData);
        }

        final Deque<SSCParser.TemplateDefinitionContext> queuedContexts = new ArrayDeque<>();

        try (final Template.Open tmplCtxs = tmpl.open()) {
            for (final SSCParser.TemplateDefinitionContext tmplContext : tmplCtxs) {
                if (currentData.emitted.contains(tmplContext)) {
                    continue;
                }
                currentData.emitted.add(tmplContext);
                queuedContexts.addFirst(tmplContext);
            }
        }

        while (!queuedContexts.isEmpty()) {
            final SSCParser.TemplateDefinitionContext tmplContext = queuedContexts.removeLast();
            final Optional<SuperstructType> optSSVar = convertAndEmit(
                    ctx,
                    tmplContext,
                    typeArgs,
                    nameRaw,
                    nameTypeResolved
            );

            if (optSSVar.isPresent())
                currentData.superstructType = optSSVar;
        }

        return TypedExpression.maybeSuperstruct(
                nameTypeResolved,
                alreadyEmitted.get(nameTypeResolved).superstructType
        );
    }

    public static List<String> getTypeArgumentsAsShorthands(
            VisitorDispatcher dispatcher,
            List<SSCParser.TypeArgumentContext> typeArgs
    ) {
        return typeArgs
                .stream()
                .map(dispatcher::visit)
                .map(TypedExpression::expression)
                .map(name -> {
                    final List<String> typedef = dispatcher.state.symbolTable().resolveTypedef(name);
                    if (typedef == null)
                        return name;
                    return String.join("", typedef);
                })
                .map(TemplateDispatchConvertor::convertTypeToIdentifierPart)
                .toList();
    }

    private String processArraySuperstructDispatch(
            SSCParser.TemplateDispatchContext ctx,
            List<String> typeArgumentsAsStrings
    ) {
        if (typeArgumentsAsStrings.size() != 1) {
            throw getInvalidNumberOfTypeArgumentsException(
                    ctx,
                    1, typeArgumentsAsStrings.size()
            );
        }

        final String typeName = typeArgumentsAsStrings.getFirst();
        final String ssName = ArraySuperstruct.typeQualifyName(typeName);

        if (emittedSpecialSuperstructs.containsKey(ssName)) {
            final SuperStruct arraySuperstruct = emittedSpecialSuperstructs.get(ssName);
            if (!ssName.equals(arraySuperstruct.name()))
                throw new AssertionError();

            return arraySuperstruct.name();
        }
        final ArraySuperstruct arraySuperstruct = new ArraySuperstruct(typeName, dispatcher);
        if (!ssName.equals(arraySuperstruct.name()))
            throw new AssertionError();
        emittedSpecialSuperstructs.put(ssName, arraySuperstruct);
        dispatcher.state.registerSuperstructIfNotDefined(arraySuperstruct, null);

        dispatcher.externalDeclarations.before().add(arraySuperstruct.emitStructDefinition() + ";\n");
        dispatcher.externalDeclarations.before().add(arraySuperstruct.emitMethodDeclarations());
        dispatcher.externalDeclarations.after().add(arraySuperstruct.emitMethodDefinitions(null));

        return arraySuperstruct.name();
    }

    private Optional<SuperstructType> convertAndEmit(
            SSCParser.TemplateDispatchContext ctx,
            SSCParser.TemplateDefinitionContext tmplContext,
            List<SSCParser.TypeArgumentContext> typeArgs,
            String nameRaw,
            String nameTypeResolved
    ) {
        final Map<String, String> typeArgMap = new HashMap<>();

        final List<TerminalNode> typeAliasIdentifiers = tmplContext.templateHeader().templateTypes().Identifier();
        final int templateTypeArgs = typeAliasIdentifiers.size();
        final int calledTypeArgs = typeArgs.size();
        if (templateTypeArgs != calledTypeArgs) {
            throw getInvalidNumberOfTypeArgumentsException(ctx, templateTypeArgs, calledTypeArgs);
        }

        for (int i = 0; i < typeArgs.size(); i++) {
            final String typeAlias = dispatcher.getLiteral(typeAliasIdentifiers.get(i));
            final String actualType = dispatcher.visit(typeArgs.get(i)).expression();

            if (typeArgMap.put(typeAlias, actualType) != null) {
                throw dispatcher.getSSCLanguageException("Duplicate type alias", ctx);
            }
        }

        dispatcher.pushReplacementsFrame();

        dispatcher.addReplacements(typeArgMap);
        Main.logger.printDebug(() -> "\tType replacements: '" + typeArgMap + "'");
        Main.logger.printDebug(() ->
                "\tCalled Type Arguments (literal): "
                + typeArgs
                        .stream()
                        .map(dispatcher::getLiteral)
                        .toList()
        );

        final TerminalNode identifier = templateContextToIdentifier(tmplContext);
        dispatcher.addTerminalReplacement(identifier, nameTypeResolved);
        Main.logger.printDebug(() -> "\tAdded identifier replacement: `" + nameRaw
                                     + "` -> `" + nameTypeResolved + "`");

        dispatcher.state.enterTemplate();
        final TypedExpression tmplConverted = visitTemplate(tmplContext);
        dispatcher.state.leaveTemplate();

        dispatcher.externalDeclarations.before().add(tmplConverted.expression());

        dispatcher.removeTerminalReplacement(identifier);
        Main.logger.printDebug(() -> "\tRemoved identifier replacement: `" + dispatcher.getLiteral(identifier) + "`");
        dispatcher.popReplacementsFrame();

        return tmplConverted.superstructVariable();
    }

    private SSCTranspilerException getInvalidNumberOfTypeArgumentsException(
            SSCParser.TemplateDispatchContext ctx,
            int expected,
            int got
    ) {
        return dispatcher.getSSCLanguageException(
                String.format(
                        "Invalid number of type arguments (expected %d, got %d)",
                        expected,
                        got
                ),
                ctx.templateDispatchTypeArguments()
        );
    }

    private TypedExpression visitTemplate(SSCParser.TemplateDefinitionContext tmplContext) {
        if (tmplContext.functionDefinition() != null) {
            return dispatcher.visit(tmplContext.functionDefinition());
        } else if (tmplContext.superStructInterface() != null) {
            return dispatcher.visit(tmplContext.superStructInterface());
        } else {
            assert tmplContext.superStructSpecifier() != null;
            return dispatcher.visit(tmplContext.superStructSpecifier());
        }
    }

    private TerminalNode templateContextToIdentifier(SSCParser.TemplateDefinitionContext tmplContext) {
        if (tmplContext.functionDefinition() != null) {
            return SSCCUtil.getIdentifierFromDeclarator(tmplContext.functionDefinition().simpleDeclaration().declarator());
        } else if (tmplContext.superStructInterface() != null) {
            return tmplContext.superStructInterface().Identifier();
        } else {
            assert tmplContext.superStructSpecifier() != null;
            return tmplContext.superStructSpecifier().Identifier();
        }
    }

    /// Creates a generic (not type specified) template name from an identifier
    public static String mangleFunctionName(String identifier) {
        return "__ssc_tmpl_" + identifier;
    }

    public static String typeSpecifyTemplateName(
            String functionName,
            List<String> typeArgumentsConverted
    ) {
        final StringBuilder sBuilder = new StringBuilder(
                functionName
        );

        for (Enumerated<String> s : Enumerator.offset(typeArgumentsConverted, 1)) {
            sBuilder.append("_")
                    .append(s.index())
                    .append(s.item())
                    .append(s.index());
        }

        return sBuilder.toString();
    }

    /**
     * return a string converted char-by-char according to this contract:
     * <table>
     *   <tr>
     *     <th>Condition</th>
     *     <th>Conversion</th>
     *   </tr>
     *   <tr>
     *     <td>char is c-identifier-part</td>
     *     <td>no conversion</td>
     *   </tr>
     *   <tr>
     *     <td>char is '*'</td>
     *     <td>'p'</td>
     *   </tr>
     *   <tr>
     *     <td>char is whitespace</td>
     *     <td>char is discarded</td>
     *   </tr>
     *   <tr>
     *     <td>any other char (invalid identifier part, not a pointer)</td>
     *     <td>'0'</td>
     *   </tr>
     * </table>
     *
     * @param type String representation of the type. Preferably should be only a single keyword (like `int` or `size_t`),
     *             but this function is made to accept any string
     */
    public static String convertTypeToIdentifierPart(
            final String type
    ) {
        final StringBuilder builder = new StringBuilder();

        final char[] charArray = type.toCharArray();
        for (int i = 0; i < charArray.length; i++) {
            final char ch = charArray[i];
            if (SSCCUtil.Text.charMayBePartOfCIdentifier(i, ch)) {
                builder.append(ch);
            } else if (ch == '*') {
                builder.append('p');
            } else if (!Character.isWhitespace(ch)) {
                // '0' is an invalid start of an identifier => must be coming from here
                builder.append('0');
            }
        }

        // Verify
        for (int i = 0; i < builder.length(); i++) {
            final char c = builder.charAt(i);

            if (SSCCUtil.Text.charMayBePartOfCIdentifier(i, c))
                continue;

            throw new IllegalStateException(
                    "Something went wrong while converting template type: \"" + type + "\". " +
                    "Convertor emitted an invalid c-identifier character '" + c + "'"
            );
        }

        return builder.toString();
    }
}
