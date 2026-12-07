package cz.mipit.sscc.ssc.compiler.visitors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.tmpl.ReplacementsFrame;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.data.var.Typedef;
import cz.mipit.sscc.util.Either;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;

/**
 * A utility "worker" class which does miscellaneous tasks akin to {@link SSCCUtil},
 * but require a {@link VisitorDispatcher} object
 */
final public class Worker {
    private final VisitorDispatcher dispatcher;

    Worker(VisitorDispatcher dispatcher) {
        this.dispatcher = Objects.requireNonNull(dispatcher);
    }

    /**
     * Creates a typedef.
     * The `typedef` declaration is added to {@link VisitorDispatcher#externalDeclarations}
     * and it's identifier is returned.
     *
     * @param prefix                  as the start of the identifier (something like {@code __ssc_typedef})
     * @param surroundingFunctionName name of the current function (may be null)
     * @param typeName                type to be typedef-d
     * @return identifier (guaranteed unique)
     */
    public String createTypedef(
            final String prefix,
            final String surroundingFunctionName,
            final SSCParser.TypeNameContext typeName
    ) {
        // specifierQualifierList abstractDeclarator?

        // typeSpecifierQualifier+
        if (SSCCUtil.typeNameIsVoid(typeName)) {
            return "void";
        }

        final List<ParseTree> identifier = SSCCUtil.allMatchingChildren(
                typeName.abstractDeclarator(),
                node -> node instanceof TerminalNode t && t.getSymbol().getType() == SSCParser.Identifier
        );
        identifier.forEach(node -> {
            throw dispatcher.getSSCLanguageException(
                    "Identifiers not allowed in lambda return types", node
            );
        });

        final String typedefIdentifier = SSCCUtil.createUniqueName(prefix, surroundingFunctionName);
        final String typedefDeclarator = insertIdentifierIntoDeclarator(
                typeName.abstractDeclarator(),
                typedefIdentifier
        );
        final String typedefSpecifiersQualifiers = dispatcher.visit(typeName.specifierQualifierList()).expression();
        final String typedef = "typedef " + typedefSpecifiersQualifiers + " " + typedefDeclarator + ";";
        dispatcher.externalDeclarations.before().add(typedef);
        return typedefIdentifier;
    }

    /**
     * Removes {@code const} from the right-most pointer (if there are any)
     *
     * @return new declarator as a string
     */
    public String getDeclaratorForLambdaPassover(
            final SSCParser.DeclaratorContext declarator,
            final String newIdentifier,
            final boolean removeConstFromRightmostPointer
    ) {
        // declarator: (pointer declarationSpecifiers?)* directDeclarator
        final StringJoiner joiner = new StringJoiner(" ");

        final SSCParser.PointerContext rightmostPointer = !removeConstFromRightmostPointer || declarator.pointer().isEmpty()
                ? null
                : declarator.pointer().getLast();

        for (final ParseTree child : declarator.children) {
            if (child instanceof SSCParser.DirectDeclaratorContext directDeclarator) {
                final String got = renameDeclarator(
                        SSCCUtil.getIdentifierFromDeclarator(declarator),
                        directDeclarator,
                        newIdentifier
                );
                joiner.add(got);
                continue;
            }

            if (child == rightmostPointer) {
                if (child == null)
                    throw new AssertionError();

                joiner.add(
                        removeConstFromPointer(rightmostPointer)
                );
                continue;
            }
            joiner.add(dispatcher.visit(child).expression());
        }

        return joiner.toString();
    }

    private String removeConstFromPointer(
            final SSCParser.PointerContext rightmostPointer
    ) {
        final StringJoiner pointerJoiner = new StringJoiner(" ");
        // (('*' | '^') typeQualifierList?)+
        for (final ParseTree pointerChild : rightmostPointer.children) {
            if (!(pointerChild instanceof SSCParser.TypeQualifierListContext typeQualifiers)) {
                pointerJoiner.add(
                        dispatcher.visit(pointerChild).expression()
                );
                continue;
            }

            for (final SSCParser.TypeQualifierContext typeQualifierContext : typeQualifiers.typeQualifier()) {
                if (typeQualifierContext.Const() != null) {
                    continue;
                }

                pointerJoiner.add(
                        dispatcher.visit(typeQualifierContext).expression()
                );
            }
        }
        return pointerJoiner.toString();
    }

    //	  Identifier attributeSpecifierSequence?
    //	| '(' declarator ')'
    //	| Identifier ':' DigitSequence         // bit field
    //	| vcSpecificModifer Identifier         // Visual C Extension
    //	| '(' vcSpecificModifer declarator ')' // Visual C Extension
    //	| gnuAttribute
    //    )
    //    ( '[' typeQualifierList? assignmentExpression? ']' attributeSpecifierSequence?
    //      | '[' 'static' typeQualifierList? assignmentExpression ']' attributeSpecifierSequence?
    //      | '[' typeQualifierList 'static' assignmentExpression ']' attributeSpecifierSequence?
    //      | '[' typeQualifierList? '*' ']' attributeSpecifierSequence?
    //      | '(' parameterTypeList ')' attributeSpecifierSequence?
    //    )*
    public String renameDeclarator(
            final TerminalNode identifierNode,
            final SSCParser.DirectDeclaratorContext directDeclarator,
            final String newIdentifier
    ) {
        final boolean hasAnyBrackets = !directDeclarator.LeftBracket().isEmpty();
        if (hasAnyBrackets) {
            dispatcher.addTerminalReplacement(identifierNode, String.format("( * %s )", newIdentifier));
        } else {
            dispatcher.addTerminalReplacement(identifierNode, newIdentifier);
        }

        final StringJoiner s = new StringJoiner(" ");
        {
            boolean hasFoundBrackets = false;
            boolean currentlyInFirstBrackets = false;
            for (final ParseTree child : directDeclarator.children) {
                if (child instanceof TerminalNode t) {
                    if (t.getSymbol().getType() == SSCParser.LeftBracket && !hasFoundBrackets) {
                        hasFoundBrackets = true;
                        currentlyInFirstBrackets = true;
                    }

                    if (currentlyInFirstBrackets && t.getSymbol().getType() == SSCParser.RightBracket) {
                        currentlyInFirstBrackets = false;
                        continue;
                    }
                }

                if (currentlyInFirstBrackets) {
                    continue;
                }

                s.add(
                        dispatcher.visit(child).expression()
                );
            }
        }

        dispatcher.removeTerminalReplacement(identifierNode);

        return s.toString();
    }

    public Optional<SuperstructType> getLambdaReturnTypeAsVariable(
            final SSCParser.TypeNameContext typeNameCtx
    ) {
        return getSSVariableFromTypeName(typeNameCtx).map(SuperstructType::toFunction);
    }

    /**
     * For example {@code (*)(int, ...)} -> {@code (*identifier)(int, ...)}.
     * (with potentially questionable formatting)
     *
     * @param ctx        Abstract declarator (no identifier)
     * @param identifier new identifier
     * @return the whole new declarator
     */
    public String insertIdentifierIntoDeclarator(
            SSCParser.AbstractDeclaratorContext ctx,
            String identifier
    ) {
        // vcSpecificModifer? pointer
        // vcSpecificModifer? pointer? directAbstractDeclarator gccDeclaratorExtension*
        if (ctx == null) {
            return identifier;
        }

        // vcSpecificModifer? pointer
        if (ctx.directAbstractDeclarator() == null) {
            return dispatcher.visit(ctx).expression() + " " + identifier;
        }

        final String vcSpecMod = ctx.vcSpecificModifer() != null
                ? dispatcher.visit(ctx.vcSpecificModifer()).expression() + " "
                : "";
        final String pointer = ctx.pointer() != null
                ? dispatcher.visit(ctx.pointer()).expression() + " "
                : "";

        return vcSpecMod +
               pointer +
               insertIdentifierIntoDeclarator(
                       ctx.directAbstractDeclarator(),
                       identifier
               );
    }

    /**
     * @see Worker#insertIdentifierIntoDeclarator(SSCParser.AbstractDeclaratorContext, String)
     */
    public String insertIdentifierIntoDeclarator(
            SSCParser.DirectAbstractDeclaratorContext ctx,
            String identifier
    ) {
        // '(' abstractDeclarator ')' gccDeclaratorExtension*
        // '[' typeQualifierList? assignmentExpression? ']'
        // '[' 'static' typeQualifierList? assignmentExpression ']'
        // '[' typeQualifierList 'static' assignmentExpression ']'
        // '[' '*' ']'
        // '(' parameterTypeList ')' gccDeclaratorExtension*
        // directAbstractDeclarator '[' typeQualifierList? assignmentExpression? ']'
        // directAbstractDeclarator '[' 'static' typeQualifierList? assignmentExpression ']'
        // directAbstractDeclarator '[' typeQualifierList 'static' assignmentExpression ']'
        // directAbstractDeclarator '[' '*' ']'
        // directAbstractDeclarator '(' parameterTypeList ')' gccDeclaratorExtension*

        if (ctx.abstractDeclarator() != null) {
            return String.format(
                    "( %s ) %s",
                    insertIdentifierIntoDeclarator(ctx.abstractDeclarator(), identifier),
                    getRestOfChildren(ctx, 3)
            );
        }

        if (ctx.directAbstractDeclarator() != null) {
            final String dirAbsDecl = insertIdentifierIntoDeclarator(
                    ctx.directAbstractDeclarator(),
                    identifier
            );
            return dirAbsDecl + getRestOfChildren(ctx, 1);
        }

        return identifier + " " + getRestOfChildren(ctx, 0);
    }

    private String getRestOfChildren(
            final ParseTree node,
            final int offset
    ) {
        final StringJoiner buf = new StringJoiner(" ");
        for (int i = offset; i < node.getChildCount(); i++) {
            final ParseTree child = node.getChild(i);
            buf.add(dispatcher.visit(child).expression());
        }
        return buf.toString();
    }

    /**
     * @param type valid type-specifier
     * @return the superstruct name if it exists (possibly as a template or typedef)
     */
    public Optional<String> superstructNameFromTypeSpecifier(
            final SSCParser.TypeSpecifierContext type
    ) {
        if (type.templateDispatch() != null) {
            return Optional.of(dispatcher.visit(type.templateDispatch()).expression());
        }
        if (type.superStructSpecifier() != null) {
            return Optional.of(dispatcher.visit(type.superStructSpecifier().Identifier()).expression());
        }
        if (type.typedefName() != null) {
            final String typedefNameString = dispatcher.visit(type.typedefName()).expression();
            return dispatcher.state
                    .getSuperstructTypedef(typedefNameString)
                    .map(Typedef::getRepresentedType)
                    .map(SuperStruct::name);
        }

        return Optional.empty();
    }

    public Optional<SuperStruct> superstructFromTypeName(
            final SSCParser.TypeNameContext typeNameCtx
    ) {
        final SSCParser.SpecifierQualifierListContext specListCtx = typeNameCtx.specifierQualifierList();
        assert specListCtx != null;

        final List<SSCParser.TypeSpecifierQualifierContext> typeSpecifierQualifierList =
                specListCtx.typeSpecifierQualifier();

        for (final SSCParser.TypeSpecifierQualifierContext ctx : typeSpecifierQualifierList) {
            if (ctx.alignmentSpecifier() != null || ctx.typeQualifier() != null) {
                continue;
            }
            //    | superStructSpecifier            // SSC: superstruct as type specifier
            //    | Superstruct? templateDispatch   // SSC: superstruct template as type specifier
            final SSCParser.TypeSpecifierContext typeSpecCtx = ctx.typeSpecifier();
            assert typeSpecCtx != null;

            final Optional<String> optSSName = superstructNameFromTypeSpecifier(typeSpecCtx);
            if (optSSName.isPresent()) {
                return optSSName.flatMap(dispatcher.state::getSuperstruct);
            }
        }

        return Optional.empty();
    }

    public Optional<Either<String, Typedef<SuperStruct>>> findSuperstructNameInDeclarationSpecifiers(
            final List<SSCParser.DeclarationSpecifierContext> declSpecs
    ) {
        for (final SSCParser.DeclarationSpecifierContext declSpec : declSpecs) {
            if (declSpec.typeSpecifier() == null) {
                continue;
            }

            final SSCParser.TypeSpecifierContext typeSpec = declSpec.typeSpecifier();
            if (typeSpec.superStructSpecifier() != null) {
                final String ssName = dispatcher.visit(typeSpec.superStructSpecifier().Identifier()).expression();
                return Optional.of(Either.left(ssName));
            }

            if (typeSpec.templateDispatch() != null) {
                final String ssName = dispatcher.visit(typeSpec.templateDispatch()).expression();
                return Optional.of(Either.left(ssName));
            }

            final Optional<Typedef<SuperStruct>> typedef = dispatcher.state.getSuperstructTypedef(
                    dispatcher.visit(typeSpec).expression()
            );
            return typedef.map(Either::right);
        }

        return Optional.empty();
    }

    /**
     * Creates a pretty name (for example for a function or superstruct) based on the current template stack.
     *
     * @param identifier to base the new one on
     * @return a "pretty" name, may not be usable in an identifier
     */
    public String getPrettyName(String identifier) {
        final StringBuilder builder = new StringBuilder(identifier);
        if (dispatcher.state.isInATemplate()) {
            final ReplacementsFrame replacementFrame = dispatcher.getReplacementsStack().getLast();
            final StringJoiner tmplJoiner = new StringJoiner(", ", "<", ">");

            replacementFrame
                    .stream()
                    .map(Map.Entry::getValue)
                    .forEach(tmplJoiner::add);

            builder.append(tmplJoiner);
        }
        return builder.toString();
    }

    /**
     * @see Worker#getPrettyName(String)
     */
    public String getPrettyName(TerminalNode identifier) {
        return getPrettyName(dispatcher.getLiteral(identifier));
    }

    /**
     * Creates a new {@link SuperstructType} from a type-name context.
     *
     * @return empty if type-name is not a superstruct
     */
    public Optional<SuperstructType> getSSVariableFromTypeName(
            final SSCParser.TypeNameContext typeNameCtx
    ) {
        return superstructFromTypeName(typeNameCtx)
                .map(ss -> SuperstructType.variable(
                        ss,
                        Pointer.fromAbstractDeclarator(dispatcher, typeNameCtx.abstractDeclarator()),
                        null
                ));
    }
}
