package cz.mipit.sscc.ssc.compiler.visitors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.tree.ErrorNode;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.RuleNode;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class FormattingConvertor extends BaseConvertorVisitor {
    @Override
    public void debugPrintDump() {
    }

    @Override
    public TypedExpression visit(ParseTree node) {
        return visitDefault(node);
    }

    /*
     * declarator
     * parameterTypeList
     * argumentExpressionList
     * enumSpecifier
     *
     * ifs/loops
     * labels
     */

    private int level;

    protected String getIndent() {
        return getIndent(level);
    }

    private String getIndent(int level) {
        return SSCCUtil.Text.INDENT.repeat(level);
    }

    private String getIndentedBlock(Supplier<String> s) {
        level++;
        final String block = s.get();
        level--;

        return "\n" + getIndent() + "{\n" + block + getIndent() + "}";
    }

    private String getNamespaceBlock(Supplier<List<String>> s) {
        assert level == 0;

        level++;

        final List<String> block = s.get();
        final StringJoiner joiner = new StringJoiner(
                "",
                "{\n",
                "}"
        );
        block.forEach(joiner::add);

        level--;

        return joiner.toString();
    }

    public FormattingConvertor(
            CommonTokenStream tokens,
            File currentFile
    ) {
        super(tokens, currentFile);

        level = 0;
    }

    @Override
    public TypedExpression visitErrorNode(ErrorNode node) {
        final String literal = getLiteral(node);

        Main.logger.printDebug("Error node: '" + literal + "'");
        return TypedExpression.nonSuperstruct(literal);
    }

    @Override
    public TypedExpression visitChildren(RuleNode node) {
        if (node.getChildCount() == 1) {
            try {
                return visit(node.getChild(0));
            } catch (final SSCTranspilerException e) {
                processTranspilerException(e);
                return TypedExpression.empty();
            }
        }
        return TypedExpression.nonSuperstruct(visitChildrenSimple(node));
    }

    private String visitChildrenSimple(RuleNode node) {
        final StringBuilder appendix = new StringBuilder();
        for (int i = 0; i < node.getChildCount(); i++) {
            final ParseTree child = node.getChild(i);

            final String childText;
            try {
                childText = visit(child).expression();
            } catch (final SSCTranspilerException e) {
                processTranspilerException(e);
                continue;
            }

            if (!appendix.isEmpty() &&
                !Character.isWhitespace(appendix.charAt(appendix.length() - 1))) {
                appendix.append(" ");
            }
            appendix.append(childText);
        }

        return appendix.toString();
    }


    @Override
    public TypedExpression visitDeclaration(SSCParser.DeclarationContext ctx) {
        if (ctx.staticAssertDeclaration() != null) {
            return visit(ctx.staticAssertDeclaration());
        }
        if (ctx.attributeDeclaration() != null) {
            return visit(ctx.attributeDeclaration());
        }

        final String declSpecs = visit(ctx.declarationSpecifiers()).expression();
        if (ctx.initDeclaratorList() == null) {
            return TypedExpression.nonSuperstruct(getIndent() + declSpecs + ";\n");
        }

        final StringJoiner initDeclJoiner = new StringJoiner(", ", " ", "");
        for (final SSCParser.InitDeclaratorContext initDecl : ctx.initDeclaratorList().initDeclarator()) {
            initDeclJoiner.add(
                    visit(initDecl).expression()
            );
        }

        return TypedExpression.nonSuperstruct(getIndent() + declSpecs + initDeclJoiner + ";\n");
    }

    // '|' '[' parameterTypeList ']' '|' '->' typeName lambdaAttributes? functionBody
    @Override
    public TypedExpression visitLambdaFunction(SSCParser.LambdaFunctionContext ctx) {
        final String paramTypeLs = visit(ctx.parameterTypeList()).expression();
        final String typeName = visit(ctx.typeName()).expression();
        final String attrs = ctx.lambdaAttributes() != null ? " " + visit(ctx.lambdaAttributes()).expression() : "";

        final SSCParser.FunctionBodyContext fnBodyCtx = ctx.functionBody();
        final String body = fnBodyCtx.compoundStatement().blockItemList() == null
                ? " " + visit(fnBodyCtx).expression()
                : visit(fnBodyCtx).expression();
        return TypedExpression.nonSuperstruct(
                String.format("|[ %s ]| -> %s%s%s", paramTypeLs, typeName, attrs, body)
        );
    }

    @Override
    public TypedExpression visitPostfixExpression(SSCParser.PostfixExpressionContext ctx) {
        if (ctx.primaryExpression() == null) {
            return super.visitPostfixExpression(ctx);
        }

        final TypedExpression primary = visit(ctx.primaryExpression());
        if (ctx.children.size() == 1) {
            return primary;
        }

        final StringBuilder res = new StringBuilder();
        for (int i = 1; i < ctx.children.size(); i++) {
            final ParseTree child = ctx.children.get(i);
            assert !(child instanceof SSCParser.PrimaryExpressionContext);

            if (child instanceof TerminalNode t &&
                (t.getSymbol().getType() == SSCParser.RightParen ||
                 t.getSymbol().getType() == SSCParser.RightBracket ||
                 t.getSymbol().getType() == SSCParser.RightBrace)
            ) {
                final int index = i - 1;
                assert index > 0;
                if (!(ctx.children.get(index) instanceof TerminalNode prevT)
                    || prevT.getSymbol().getType() != SSCParser.LeftParen) {
                    res.append(' ');
                }
            }

            res.append(visit(child).expression());

            if (child instanceof TerminalNode t &&
                (t.getSymbol().getType() == SSCParser.LeftParen ||
                 t.getSymbol().getType() == SSCParser.LeftBracket ||
                 t.getSymbol().getType() == SSCParser.LeftBrace)
            ) {
                final int index = i + 1;
                assert index <= ctx.children.size();
                if (!(ctx.children.get(index) instanceof TerminalNode nextT)
                    || nextT.getSymbol().getType() != SSCParser.RightParen) {
                    res.append(' ');
                }
            }
        }

        return TypedExpression.nonSuperstruct(primary.expression() + res);
    }

    @Override
    public TypedExpression visitTemplateDispatchTypeArguments(SSCParser.TemplateDispatchTypeArgumentsContext ctx) {
        // '<' typeArgument (',' typeArgument)* '>'
        final StringJoiner joiner = new StringJoiner(", ", "<", ">");
        for (final SSCParser.TypeArgumentContext tc : ctx.typeArgument()) {
            final String converted = visit(tc).expression();
            joiner.add(converted);
        }
        return TypedExpression.nonSuperstruct(joiner.toString());
    }

    @Override
    public TypedExpression visitTemplateDispatch(SSCParser.TemplateDispatchContext ctx) {
        return TypedExpression.nonSuperstruct(
                visit(ctx.Identifier()).expression() + visit(ctx.templateDispatchTypeArguments()).expression()
        );
    }

    // Template '<' templateTypes '>'
    @Override
    public TypedExpression visitTemplateHeader(SSCParser.TemplateHeaderContext ctx) {
        return TypedExpression.nonSuperstruct("tmpl<" + visit(ctx.templateTypes()).expression() + ">\n");
    }

    // Identifier (',' Identifier)*
    @Override
    public TypedExpression visitTemplateTypes(SSCParser.TemplateTypesContext ctx) {
        return TypedExpression.nonSuperstruct(
                ctx.Identifier()
                        .stream()
                        .map(id -> visit(id).expression())
                        .collect(Collectors.joining(", "))
        );
    }

    @Override
    public TypedExpression visitTemplateDefinition(SSCParser.TemplateDefinitionContext ctx) {
        if (ctx.superStructSpecifier() == null) {
            return super.visitTemplateDefinition(ctx);
        }

        return TypedExpression.nonSuperstruct(
                visit(ctx.templateHeader()).expression() + visit(ctx.superStructSpecifier()).expression() + ";\n"
        );
    }

    // Superstruct Identifier Interface '{' (functionHeader ';')+ '}'
    @Override
    public TypedExpression visitSuperStructInterface(SSCParser.SuperStructInterfaceContext ctx) {
        final String ssTerminal = visit(ctx.Superstruct()).expression();
        final String ident = visit(ctx.Identifier()).expression();
        final String intfcTerminal = visit(ctx.Interface()).expression();
        return TypedExpression.nonSuperstruct(
                """
                        %s %s %s
                        %s
                        """
                        .formatted(
                                ssTerminal,
                                ident,
                                intfcTerminal,
                                getNamespaceBlock(() -> convertFunctionHeaderContexts(
                                        ctx.superStructInterfaceMember()
                                                .stream()
                                                .map(SSCParser.SuperStructInterfaceMemberContext::simpleDeclaration)
                                                .toList()
                                ))
                        )
        );
    }

    // attributeSpecifierSequence? declarationSpecifiers? declarator
    private List<String> convertFunctionHeaderContexts(
            List<SSCParser.SimpleDeclarationContext> functionHeaderContexts
    ) {
        enum SSCSpecifier {
            NONE,
            PURE, PRIVATE, CLASSWIDE, COPYPASS,
            ;

            static SSCSpecifier from(SSCParser.DeclarationSpecifierContext declSpec) {
                if (declSpec.superstructMemberDeclarationSpecifier() == null) {
                    return NONE;
                }

                final SSCParser.SuperstructMemberDeclarationSpecifierContext fnSpec =
                        declSpec.superstructMemberDeclarationSpecifier();
                if (fnSpec.Classwide() != null) {
                    return CLASSWIDE;
                }
                if (fnSpec.Pure() != null) {
                    return PURE;
                }
                if (fnSpec.Private() != null) {
                    return PRIVATE;
                }
                if (fnSpec.CopyPass() != null) {
                    return COPYPASS;
                }

                return NONE;
            }

            static SSCSpecifier from(SSCParser.SimpleDeclarationContext functionHeaderContext) {
                if (functionHeaderContext.declarationSpecifiers() == null) {
                    return NONE;
                }
                final var declSpecsCtx = functionHeaderContext.declarationSpecifiers();
                // declarationSpecifier+
                if (declSpecsCtx.declarationSpecifier().isEmpty()) {
                    return NONE;
                }

                for (SSCParser.DeclarationSpecifierContext declSpecCtx : declSpecsCtx.declarationSpecifier()) {
                    final SSCSpecifier s = from(declSpecCtx);
                    if (s != NONE) {
                        return s;
                    }
                }
                return NONE;
            }
        }

        SSCSpecifier prevSpecifier = null;
        final List<String> res = new ArrayList<>();
        for (final SSCParser.SimpleDeclarationContext fnHeader : functionHeaderContexts) {

            final SSCSpecifier curr = SSCSpecifier.from(fnHeader);
            if (prevSpecifier != null && curr != prevSpecifier) {
                res.add("\n");
            }
            prevSpecifier = curr;

            res.add(getIndent() + visit(fnHeader).expression() + ";\n");
        }
        return res;
    }

    // Superstruct Identifier '{' superStructBody '}'
    @Override
    public TypedExpression visitSuperStructSpecifier(SSCParser.SuperStructSpecifierContext ctx) {
        final String ssTerminal = visit(ctx.Superstruct()).expression();
        final String spec = ssTerminal + " " + visit(ctx.Identifier()).expression();
        if (ctx.superStructBody() == null) {
            return TypedExpression.nonSuperstruct(spec);
        }
        return TypedExpression.nonSuperstruct(spec + "\n" + visit(ctx.superStructBody()).expression());
    }

    // superStructMember+
    @Override
    public TypedExpression visitSuperStructBody(SSCParser.SuperStructBodyContext ctx) {
        return TypedExpression.nonSuperstruct(
                getNamespaceBlock(() -> ctx.superStructMember()
                        .stream()
                        .map(member -> visit(member).expression())
                        .toList()
                )
        );
    }

    @Override
    public TypedExpression visitSuperStructMember(SSCParser.SuperStructMemberContext ctx) {
        if (ctx.functionDefinition() == null) {
            return super.visitSuperStructMember(ctx);
        }

        return TypedExpression.nonSuperstruct("\n" + getIndent() + visit(ctx.functionDefinition()).expression());
    }

    @Override
    public TypedExpression visitFunctionDefinition(SSCParser.FunctionDefinitionContext ctx) {
        return TypedExpression.nonSuperstruct(super.visitFunctionDefinition(ctx).expression() + "\n");
    }

    // FlagsSet attributeSpecifierSequence? gnuAttributes? Identifier? '{' flagsInitializerList ','? '}'
    @Override
    public TypedExpression visitFlagsSpecifier(SSCParser.FlagsSpecifierContext ctx) {
        if (ctx.flagsInitializerList() == null) {
            return super.visitFlagsSpecifier(ctx);
        }

        final String key = visit(ctx.FlagsSet()).expression();

        return TypedExpression.nonSuperstruct(
                key + " " + (ctx.Identifier() == null ? "" : visit(ctx.Identifier()).expression() + " ")
                + getIndentedBlock(() -> visit(ctx.flagsInitializerList()).expression())
        );
    }

    // 'enum' attributeSpecifierSequence? gnuAttributes? Identifier? (':' typeName)?
    // enumTypeSpecifier? '{' enumeratorList ','? '}'
    @Override
    public TypedExpression visitEnumSpecifier(SSCParser.EnumSpecifierContext ctx) {
        if (ctx.enumeratorList() == null) {
            return super.visitEnumSpecifier(ctx);
        }

        final StringJoiner sBuilder = new StringJoiner(" ");

        sBuilder.add("enum");
        if (ctx.attributeSpecifierSequence() != null) {
            sBuilder.add(visit(ctx.attributeSpecifierSequence()).expression());
        }
        if (ctx.gnuAttributes() != null) {
            sBuilder.add(visit(ctx.gnuAttributes()).expression());
        }
        if (ctx.Identifier() != null) {
            sBuilder.add(visit(ctx.Identifier()).expression());
        }
        if (ctx.Colon() != null) {
            assert ctx.typeName() != null;
            sBuilder.add(visit(ctx.Colon()).expression());
            sBuilder.add(visit(ctx.typeName()).expression());
        }
        if (ctx.enumTypeSpecifier() != null) {
            sBuilder.add(visit(ctx.enumTypeSpecifier()).expression());
        }
        final String block = getIndentedBlock(() -> visit(ctx.enumeratorList()).expression());

        return TypedExpression.nonSuperstruct(sBuilder + block);
    }

    // enumerator (',' enumerator)*
    @Override
    public TypedExpression visitEnumeratorList(SSCParser.EnumeratorListContext ctx) {
        final StringBuilder sBuilder = new StringBuilder();
        for (final SSCParser.EnumeratorContext c : ctx.enumerator()) {
            sBuilder.append(getIndent())
                    .append(visit(c).expression())
                    .append(",\n");
        }
        return TypedExpression.nonSuperstruct(sBuilder.toString());
    }

    // flagsInitializer (',' flagsInitializer)*
    @Override
    public TypedExpression visitFlagsInitializerList(SSCParser.FlagsInitializerListContext ctx) {
        final StringBuilder builder = new StringBuilder();
        for (final SSCParser.FlagsInitializerContext fic : ctx.flagsInitializer()) {
            final String c = visit(fic).expression();

            builder
                    .append(getIndent())
                    .append(c)
                    .append(",\n");
        }

        return TypedExpression.nonSuperstruct(builder.toString());
    }

    // (gnuAttribute? pointer declarationSpecifiers?)* (gnuAttribute* directDeclarator gccDeclaratorExtension*)
    @Override
    public TypedExpression visitDeclarator(SSCParser.DeclaratorContext ctx) {
        final StringBuilder builder = new StringBuilder();
        for (int i = 0; i < ctx.children.size(); i++) {
            final ParseTree child = ctx.children.get(i);
            final boolean isLast = i == (ctx.children.size() - 1);

            builder.append(visit(child).expression());

            if (!(child instanceof SSCParser.PointerContext) && !isLast) {
                builder.append(" ");
            }
        }

        return TypedExpression.nonSuperstruct(builder.toString());
    }

    // (('*' | '^') typeQualifierList?)+
    @Override
    public TypedExpression visitPointer(SSCParser.PointerContext ctx) {
        final StringBuilder builder = new StringBuilder();
        for (int i = 0; i < ctx.children.size(); i++) {
            final ParseTree child = ctx.children.get(i);
            builder.append(visit(child).expression());
            if (!(child instanceof TerminalNode)) {
                builder.append(" ");
            }
        }
        return TypedExpression.nonSuperstruct(builder.toString());
    }

    // (
    //      Identifier attributeSpecifierSequence?
    //      | '(' declarator ')'
    //      | Identifier ':' DigitSequence         // bit field
    //      | vcSpecificModifer Identifier         // Visual C Extension
    //      | '(' vcSpecificModifer declarator ')' // Visual C Extension
    //      | gnuAttribute
    // )
    // (
    //      '[' typeQualifierList? assignmentExpression? ']' attributeSpecifierSequence?
    //      | '[' 'static' typeQualifierList? assignmentExpression ']' attributeSpecifierSequence?
    //      | '[' typeQualifierList 'static' assignmentExpression ']' attributeSpecifierSequence?
    //      | '[' typeQualifierList? '*' ']' attributeSpecifierSequence?
    //      | '(' parameterTypeList ')' attributeSpecifierSequence?
    // )*
    @Override
    public TypedExpression visitDirectDeclarator(SSCParser.DirectDeclaratorContext ctx) {
        final String fst;
        final int lastChild;
        if (ctx.Identifier() != null) {
            final String ident = visit(ctx.Identifier()).expression();

            if (ctx.Colon() != null) {
                // Identifier ':' DigitSequence
                fst = ident + " : " + visit(ctx.DigitSequence()).expression();
                lastChild = 3;
            } else if (ctx.vcSpecificModifer() != null) {
                // vcSpecificModifer Identifier
                fst = visit(ctx.vcSpecificModifer()).expression() + " " + ident;
                lastChild = 2;
            } else {
                // Identifier attributeSpecifierSequence?
                final String att;
                if (ctx.children.size() > 1 && ctx.children.get(1) instanceof SSCParser.AttributeSpecifierSequenceContext ass) {
                    lastChild = 2;
                    att = visit(ass).expression();
                } else {
                    lastChild = 1;
                    att = "";
                }
                fst = ident + att;
            }
        } else if (ctx.declarator() != null) {
            final String sub;
            if (ctx.vcSpecificModifer() != null) {
                // '(' vcSpecificModifer declarator ')'
                sub = visit(ctx.vcSpecificModifer()).expression() + visit(ctx.declarator()).expression();
                lastChild = 4;
            } else {
                // '(' declarator ')'
                sub = visit(ctx.declarator()).expression();
                lastChild = 3;
            }
            fst = "( " + sub + " )";
        } else {
            // gnuAttribute
            assert ctx.gnuAttribute() != null;
            fst = visit(ctx.gnuAttribute()).expression();
            lastChild = 1;
        }
        final StringBuilder builder = new StringBuilder();
        builder.append(fst);

        for (int i = lastChild; i < ctx.children.size(); i++) {
            final ParseTree child = ctx.children.get(i);
            if (child instanceof TerminalNode t) {
                if (
                        (t.getSymbol().getType() == SSCParser.RightBracket)
                        || (t.getSymbol().getType() == SSCParser.RightParen
                            && parameterTypeListIsNotEmpty((SSCParser.ParameterTypeListContext) ctx.children.get(i - 1)))
                ) {
                    builder.append(" ");
                }
            }

            builder.append(visit(child).expression());

            if (child instanceof TerminalNode t) {
                if (
                        (t.getSymbol().getType() == SSCParser.LeftBracket)
                        || (t.getSymbol().getType() == SSCParser.LeftParen
                            && parameterTypeListIsNotEmpty((SSCParser.ParameterTypeListContext) ctx.children.get(i + 1)))
                ) {
                    builder.append(" ");
                }
            }
        }

        return TypedExpression.nonSuperstruct(builder.toString());
    }

    private static boolean parameterTypeListIsNotEmpty(SSCParser.ParameterTypeListContext ctx) {
        final List<SSCParser.ParameterDeclarationContext> paramsDecls = ctx.parameterList().parameterDeclaration();
        return paramsDecls.size() > 1 || paramsDecls.getFirst().declarationSpecifiers() != null;
    }

    @Override
    public TypedExpression visitUnaryExpression(SSCParser.UnaryExpressionContext ctx) {
        int nSkip = 0;
        final StringBuilder fstBuilder = new StringBuilder();
        for (int i = 0; i < ctx.children.size(); i++) {
            final ParseTree child = ctx.children.get(i);
            if (!(child instanceof TerminalNode t) ||
                (t.getSymbol().getType() != SSCParser.PlusPlus &&
                 t.getSymbol().getType() != SSCParser.MinusMinus &&
                 t.getSymbol().getType() != SSCParser.Sizeof)
            ) {
                break;
            }

            fstBuilder.append(visit(child).expression());
            fstBuilder.append(' ');
            nSkip++;
        }

        final String fst = fstBuilder.toString();

        final String rest = ctx.children
                .stream()
                .skip(nSkip)
                .map(child -> visit(child).expression())
                .collect(Collectors.joining());

        return TypedExpression.nonSuperstruct(fst + rest);
    }

    @Override
    public TypedExpression visitInitializer(SSCParser.InitializerContext ctx) {
        if (ctx.LeftBrace() == null) {
            return super.visitInitializer(ctx);
        }
        if (ctx.initializerList() == null) {
            return TypedExpression.nonSuperstruct("{}");
        }

        return TypedExpression.nonSuperstruct(
                getIndentedBlock(() ->
                        visit(ctx.initializerList()).expression() + (ctx.Comma() != null ? "," : "") + "\n"
                )
        );
    }

    // designation? initializer (',' designation? initializer)*
    @Override
    public TypedExpression visitInitializerList(SSCParser.InitializerListContext ctx) {
        final StringBuilder builder = new StringBuilder(getIndent());

        for (int i = 0; i < ctx.getChildCount(); i++) {
            final ParseTree child = ctx.getChild(i);

            if (child instanceof SSCParser.DesignationContext designation) {
                builder
                        .append(visit(designation).expression())
                        .append(" ");
            } else if (child instanceof SSCParser.InitializerContext initializer) {
                builder.append(
                        visit(initializer).expression()
                );
            } else if (child instanceof TerminalNode terminal) {
                assert terminal.getSymbol().getType() == SSCParser.Comma;
                builder
                        .append(",\n")
                        .append(getIndent());
            }
        }

        return TypedExpression.nonSuperstruct(builder.toString());
    }

    @Override
    public TypedExpression visitDesignator(SSCParser.DesignatorContext ctx) {
        if (ctx.gnuArrayDesignator() != null) {
            return super.visitDesignator(ctx);
        }

        return TypedExpression.nonSuperstruct("." + visit(ctx.Identifier()).expression());
    }

    // '_Static_assert' '(' constantExpression (',' StringLiteral)? ')' ';'
    @Override
    public TypedExpression visitStaticAssertDeclaration(SSCParser.StaticAssertDeclarationContext ctx) {
        final String constantExpression = visit(ctx.constantExpression()).expression();
        final String strLiteral = ctx.StringLiteral() != null ? ", " + visit(ctx.StringLiteral()).expression() : "";
        return TypedExpression.nonSuperstruct("_Static_assert( " + constantExpression + strLiteral + " );\n");
    }

    @Override
    public TypedExpression visitStatement(SSCParser.StatementContext ctx) {
        final String s = super.visitStatement(ctx).expression();

        if (s.length() <= 3 ||
            s.charAt(s.length() - 1) != '\n' ||
            s.charAt(s.length() - 2) != ';' ||
            s.charAt(s.length() - 3) != ' '
        ) {
            return TypedExpression.nonSuperstruct(s);
        }

        final StringBuilder builder = new StringBuilder(s);
        builder.deleteCharAt(builder.length() - 3);

        return TypedExpression.nonSuperstruct(builder.toString());
    }

    @Override
    public TypedExpression visitCompoundStatement(SSCParser.CompoundStatementContext ctx) {
        if (ctx.blockItemList() == null) {
            return TypedExpression.nonSuperstruct(
                    visit(ctx.LeftBrace()).expression() + visit(ctx.RightBrace()).expression()
            );
        }

        return TypedExpression.nonSuperstruct(
                getIndentedBlock(() -> visit(ctx.blockItemList()).expression())
        );
    }

    // TODO: make configurable
    private static final int LIMIT_LINES = 4;
    private static final int LIMIT_CHARS = 80;

    // blockItem+
    @Override
    public TypedExpression visitBlockItemList(SSCParser.BlockItemListContext ctx) {
        int prevLines = 0;
        int prevChars = 0;
        boolean justLinebroke = false;

        final StringBuilder builder = new StringBuilder();

        final List<SSCParser.BlockItemContext> blockItems = ctx.blockItem();
        for (int i = 0; i < blockItems.size(); i++) {
            final SSCParser.BlockItemContext blockItemContext = blockItems.get(i);

            final String blockItemString = visit(blockItemContext).expression();
            final int nLines = (int) blockItemString.lines().count();
            final int nChars = blockItemString.length();

            final boolean linebreakBefore = i != 0
                                            && !justLinebroke
                                            && (lineTooLongOrTooManyLines(prevLines, prevChars)
                                                || lineTooLongOrTooManyLines(nLines, nChars));
            final boolean linebreakAfter_ = i != blockItems.size() - 1
                                            && lineTooLongOrTooManyLines(nLines, nChars);

            if (linebreakBefore) {
                builder.append("\n");
            }
            builder.append(blockItemString);
            if (linebreakAfter_) {
                builder.append("\n");
            }

            justLinebroke = linebreakAfter_;
            prevLines = nLines;
            prevChars = nChars;
        }

        return TypedExpression.nonSuperstruct(builder.toString());
    }

    private static boolean lineTooLongOrTooManyLines(final int nLines, final int nChars) {
        assert nLines >= 0;
        if (nLines == 0)
            return false;

        return nChars / nLines > LIMIT_CHARS || nLines > LIMIT_LINES;
    }

    @Override
    public TypedExpression visitStructOrUnionSpecifier(SSCParser.StructOrUnionSpecifierContext ctx) {
        if (ctx.memberDeclarationList() == null) {
            return super.visitStructOrUnionSpecifier(ctx);
        }

        final String structOrUnion = visit(ctx.structOrUnion()).expression();
        final String attributes = ctx.attributeSpecifierSequence() != null
                ? " " + visit(ctx.attributeSpecifierSequence()).expression()
                : "";
        final String gnuAttributes = ctx.gnuAttributes() != null
                ? " " + visit(ctx.gnuAttributes()).expression()
                : "";
        final String identifier = ctx.Identifier() != null
                ? " " + visit(ctx.Identifier()).expression()
                : "";

        final String block = getIndentedBlock(() -> visit(ctx.memberDeclarationList()).expression());

        return TypedExpression.nonSuperstruct(structOrUnion + attributes + gnuAttributes + identifier + block);
    }

    @Override
    public TypedExpression visitMemberDeclaration(SSCParser.MemberDeclarationContext ctx) {
        if (ctx.staticAssertDeclaration() != null) {
            return visit(ctx.staticAssertDeclaration());
        }

        if (ctx.memberDeclaration() != null) {
            return TypedExpression.nonSuperstruct(
                    visit(ctx.KW__extension__()).expression() + " " + visit(ctx.memberDeclaration()).expression()
            );
        }

        final String attributes = ctx.attributeSpecifierSequence() != null
                ? visit(ctx.attributeSpecifierSequence()).expression() + " "
                : "";
        final String specifierQualifierList = visit(ctx.specifierQualifierList()).expression();
        final String memberDeclList = ctx.memberDeclaratorList() != null
                ? " " + visit(ctx.memberDeclaratorList()).expression()
                : "";

        return TypedExpression.nonSuperstruct(getIndent() + attributes + specifierQualifierList + memberDeclList + ";\n");
    }

    // parameterList (',' '...')?
    // '...'
    @Override
    public TypedExpression visitParameterTypeList(SSCParser.ParameterTypeListContext ctx) {
        if (ctx.parameterList() == null) {
            return super.visitParameterTypeList(ctx);
        }

        final StringJoiner joiner = new StringJoiner(", ");
        final String paramList = visit(ctx.parameterList()).expression();
        joiner.add(paramList);

        if (ctx.Ellipsis() != null) {
            joiner.add("...");
        }

        return TypedExpression.nonSuperstruct(joiner.toString());
    }

    // parameterDeclaration (',' parameterDeclaration)*
    @Override
    public TypedExpression visitParameterList(SSCParser.ParameterListContext ctx) {
        final StringJoiner joiner = new StringJoiner(", ");
        for (final SSCParser.ParameterDeclarationContext p : ctx.parameterDeclaration()) {
            joiner.add(visit(p).expression());
        }

        return TypedExpression.nonSuperstruct(joiner.toString());
    }

    // assignmentExpression (',' assignmentExpression)*
    @Override
    public TypedExpression visitArgumentExpressionList(SSCParser.ArgumentExpressionListContext ctx) {
        final StringJoiner joiner = new StringJoiner(", ");

        for (SSCParser.AssignmentExpressionContext a : ctx.assignmentExpression()) {
            joiner.add(visit(a).expression());
        }

        return TypedExpression.nonSuperstruct(joiner.toString());
    }

    private boolean EXT_justLinebroke = false;

    @Override
    public TypedExpression visitExternalDeclaration(SSCParser.ExternalDeclarationContext ctx) {
        final String s = super.visitExternalDeclaration(ctx).expression();

        final int nLines = (int) s.lines().count();

        if (nLines > LIMIT_LINES) {
            final String linebreakBefore = EXT_justLinebroke ? "" : "\n";

            EXT_justLinebroke = true;
            return TypedExpression.nonSuperstruct(linebreakBefore + s + "\n");
        }

        EXT_justLinebroke = false;
        return TypedExpression.nonSuperstruct(s);
    }

    // Attribute '(' '(' gnuAttributeList ')' ')'
    @Override
    public TypedExpression visitGnuAttribute(SSCParser.GnuAttributeContext ctx) {
        final String attr = visit(ctx.Attribute()).expression();
        final String list = visit(ctx.gnuAttributeList()).expression();

        return TypedExpression.nonSuperstruct("%s((%s))".formatted(attr, list));
    }

    @Override
    public TypedExpression visitExpressionStatement(SSCParser.ExpressionStatementContext ctx) {
        return TypedExpression.nonSuperstruct(getIndent() + super.visitExpressionStatement(ctx).expression() + "\n");
    }

    //iterationStatement
    //    : While '(' expression ')' statement
    //    | Do statement While '(' expression ')' ';'
    //    | For '(' forCondition ')' statement
    //    ;
    @Override
    public TypedExpression visitIterationStatement(SSCParser.IterationStatementContext ctx) {
        return TypedExpression.nonSuperstruct(getIndent() + visitIterationStatement_(ctx) + "\n");
    }

    private String visitIterationStatement_(SSCParser.IterationStatementContext ctx) {
        final String visitedStatement;
        if (ctx.statement().compoundStatement() == null) {
            level++;
            visitedStatement = "\n" + visit(ctx.statement()).expression();
            level--;
        } else {
            final String s = visit(ctx.statement()).expression();
            if (ctx.Do() != null) {
                visitedStatement = s + "\n";
            } else {
                visitedStatement = s;
            }
        }

        final String lParen = visit(ctx.LeftParen()).expression();
        final String rParen = visit(ctx.RightParen()).expression();

        if (ctx.Do() != null) {
            return visit(ctx.Do()).expression() + visitedStatement
                   + getIndent() + visit(ctx.While()).expression() + " "
                   + lParen + " " + visit(ctx.expression()).expression() + " " + rParen + ";";
        }

        final String keyword = visit(ctx.children.getFirst()).expression();

        final ParseTree conditionalNode = ctx.expression() != null ? ctx.expression() : ctx.forCondition();
        final String conditional = visit(conditionalNode).expression();

        return keyword + " " + lParen + " " + conditional + " " + rParen + visitedStatement;
    }

    @Override
    public TypedExpression visitForCondition(SSCParser.ForConditionContext ctx) {
        return super.visitForCondition(ctx);
    }

    //selectionStatement
    //    : 'if' '(' expression ')' statement ('else' statement)?
    //    | 'switch' '(' expression ')' statement
    //    ;
    @Override
    public TypedExpression visitSelectionStatement(SSCParser.SelectionStatementContext ctx) {
        return TypedExpression.nonSuperstruct(getIndent() + visitSelectionStatement_(ctx) + "\n");
    }

    private String visitSelectionStatement_(SSCParser.SelectionStatementContext ctx) {
        if (ctx.statement().getFirst().compoundStatement() != null) {
            return super.visitSelectionStatement(ctx).expression();
        }

        if (!(ctx.children.getFirst() instanceof TerminalNode t)) {
            throw new AssertionError();
        }

        final String selectionKeyword = visit(t).expression();
        final String expression = visit(ctx.expression()).expression();
        level++;
        final String statement = visit(ctx.statement().getFirst()).expression();
        level--;

        if (ctx.Else() == null) {
            return selectionKeyword + " ( " + expression + " )\n" + statement;
        }

        assert ctx.statement().size() == 2;

        final String elseKeyword = visit(ctx.Else()).expression();

        final SSCParser.StatementContext elseStatementCtx = ctx.statement().getLast();

        final boolean elif = elseStatementCtx.selectionStatement() != null && elseStatementCtx.selectionStatement().If() != null;
        final boolean compound = elseStatementCtx.compoundStatement() != null;
        final boolean shouldIndent = !elif && !compound;
        if (shouldIndent)
            level++;
        final String linebreak = !shouldIndent ? "" : "\n";

        String elseStatement = visit(elseStatementCtx).expression();
        if (elif) {
            elseStatement = " " + elseStatement.strip();
        }

        if (shouldIndent)
            level--;

        return selectionKeyword + " ( " + expression + " )\n"
               + statement + getIndent() + elseKeyword + linebreak
               + elseStatement;
    }

    //jumpStatement
    //    : (
    //        'goto' Identifier
    //        | 'continue'
    //        | 'break'
    //        | 'return' expression?
    //        | 'goto' unaryExpression // GCC extension
    //    ) ';'
    @Override
    public TypedExpression visitJumpStatement(SSCParser.JumpStatementContext ctx) {
        return TypedExpression.nonSuperstruct(getIndent() + super.visitJumpStatement(ctx).expression() + "\n");
    }

    //labeledStatement
    //    : Identifier ':' statement?
    //    | Label Identifier ';'
    //    | 'case' constantExpression ':' statement
    //    | 'default' ':' statement
    //    ;
    @Override
    public TypedExpression visitLabeledStatement(SSCParser.LabeledStatementContext ctx) {
        assert level > 0;

        level--;
        final String s = getIndent() + visitLabeledStatement_(ctx);
        level++;

        return TypedExpression.nonSuperstruct(s);
    }

    private String visitLabeledStatement_(SSCParser.LabeledStatementContext ctx) {
        final TerminalNode colonNode = ctx.Colon();
        if (colonNode == null) {
            // Label Identifier ';'
            return visit(ctx.Label()).expression() + " " + visit(ctx.Identifier()).expression() + ";";
        }

        final String colon = visit(colonNode).expression();

        final SSCParser.StatementContext statementCtx = ctx.statement();

        final String statementFormatted;
        if (statementCtx != null) {
            level++;
            final String statementLiteral = visit(statementCtx).expression();
            statementFormatted = statementCtx.compoundStatement() != null
                    ? " " + statementLiteral
                    : "\n" + statementLiteral;
            level--;
        } else {
            statementFormatted = "";
        }

        if (ctx.Identifier() != null) {
            // Identifier ':' statement?
            final String identifier = visit(ctx.Identifier()).expression();
            return identifier + colon + statementFormatted;
        }

        if (ctx.Case() != null) {
            // 'case' constantExpression ':' statement
            final String constantExpression = visit(ctx.constantExpression()).expression();
            return visit(ctx.Case()).expression() + " " + constantExpression + colon + statementFormatted;
        }

        // 'default' ':' statement
        final String default_ = visit(ctx.Default()).expression();

        return default_ + colon + statementFormatted;
    }

    // logicalOrExpression (Question expression Colon conditionalExpression)?
    // 'if' logicalOrExpression 'then' expression 'else' conditionalExpression
    @Override
    public TypedExpression visitConditionalExpression(SSCParser.ConditionalExpressionContext ctx) {
        if (ctx.conditionalExpression() == null) {
            return visit(ctx.logicalOrExpression());
        }
        return TypedExpression.nonSuperstruct(condExprHelper(ctx));
    }

    private String condExprHelper(final SSCParser.ConditionalExpressionContext orig) {
        final List<String> ifs = new ArrayList<>();
        final List<String> thens = new ArrayList<>();
        final List<String> elses = new ArrayList<>();
        final List<String> conds = new ArrayList<>();
        final List<String> exprs = new ArrayList<>();
        String last = null;

        for (SSCParser.ConditionalExpressionContext ctx = orig; ctx != null; ctx = ctx.conditionalExpression()) {
            if (ctx.conditionalExpression() == null) {
                last = visit(ctx.logicalOrExpression()).expression();
                continue;
            }

            ifs.add(
                    ctx.If() != null ? visit(ctx.If()).expression() : ""
            );
            thens.add(
                    ctx.Then() != null ? visit(ctx.Then()).expression() : visit(ctx.Question()).expression()
            );
            elses.add(
                    ctx.Else() != null ? visit(ctx.Else()).expression() : visit(ctx.Colon()).expression()
            );

            conds.add(
                    visit(ctx.logicalOrExpression()).expression()
            );
            exprs.add(
                    visit(ctx.expression()).expression()
            );
        }
        assert conds.size() == exprs.size();
        assert last != null;

        if (conds.isEmpty()) {
            // logicalOrExpression
            return last;
        }
        if (conds.size() == 1) {
            return String.format(
                    "%s %s %s %s %s %s",
                    ifs.getFirst(), conds.getFirst(),
                    thens.getFirst(), exprs.getFirst(),
                    elses.getFirst(), last
            );
        }

        assert !conds.isEmpty();
        final boolean padIfThenElses = ifs.stream().anyMatch(s -> !s.isBlank());

        final int maxCondLength = conds.stream().mapToInt(String::length).max().getAsInt();

        final StringBuilder builder = new StringBuilder(
                "\n" + getIndent(level + 1) + " "
        );
        for (int i = 0; i < conds.size(); i++) {
            final boolean isFirst = i == 0;
            final boolean isLast = i == conds.size() - 1;

            String if_ = ifs.get(i);
            if (padIfThenElses && if_.isEmpty()) {
                if_ = "  ";
            }

            String then = thens.get(i);
            if (padIfThenElses && "?".equals(then)) {
                then += "   ";
            }

            String else_ = elses.get(i);
            if (padIfThenElses && ":".equals(else_)) {
                else_ += "   ";
            }

            final String fstPad = isFirst ? " ".repeat(else_.length()) : "";

            final String condition = conds.get(i);
            final String conditionPadding = " ".repeat(maxCondLength - condition.length());

            final String expression = exprs.get(i);

            final int constantStuffLength = (else_ + " " + if_ + "  ").length();

            final String elseIndent = getIndent(level + 1)
                                      + (!isLast ? "" : " ".repeat(maxCondLength + constantStuffLength));

            final String e = fstPad + if_ + " " + condition + conditionPadding + " "
                             + then + " " + expression + "\n"
                             + elseIndent + else_ + " ";
            builder.append(e);
        }
        builder.append(last);

        return builder.toString();
    }
}
