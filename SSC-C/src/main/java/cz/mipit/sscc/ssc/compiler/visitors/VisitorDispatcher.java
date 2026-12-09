package cz.mipit.sscc.ssc.compiler.visitors;

import antlr.ssc.SSCLexer;
import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.tmpl.ReplacementsFrame;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;
import cz.mipit.sscc.ssc.compiler.visitors.collectors.Collector;
import cz.mipit.sscc.ssc.compiler.visitors.collectors.DeclarationCollector;
import cz.mipit.sscc.ssc.compiler.visitors.collectors.ParameterCollector;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.AssignmentConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.Convertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.CustomDeclSpecConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.DeclarationConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.FlagsConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.FunctionDefinitionConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.LambdaConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.ParameterTypeListConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.PostfixExpressionConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.PrimaryExpressionConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.SimpleDeclarationConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.SuperstructConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.SuperstructInterfaceConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.SuperstructMemberConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.SwitchExpressionConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.TemplateDefinitionConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.TemplateDispatchConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.TernaryOperatorConvertor;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.TypeSpecifierConvertor;
import cz.mipit.sscc.util.Dumpable;
import cz.mipit.sscc.util.Util;
import cz.mipit.sscc.util.VisitorInput;
import cz.mipit.sscc.util.annotations.Nullable;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public class VisitorDispatcher extends TypingConvertor {
    public final CompilerState state;
    public final Worker worker;

    public final Dumpable externalDeclarations = new Dumpable();
    public final Dumpable blockItems = new Dumpable();

    private final Deque<ReplacementsFrame> replacementsStack = new ArrayDeque<>();
    private final Map<TerminalNode, String> terminalReplacements = new HashMap<>();

    // Set of parameter-type-lists which need `this` added as the first parameter
    private final Set<SSCParser.ParameterTypeListContext> toInjectWithThis = new HashSet<>();

    private final Map<Class<? extends ParserRuleContext>, Convertor<? extends ParserRuleContext>> convertors = new HashMap<>();
    private final Map<Class<? extends ParserRuleContext>, Collector<? extends ParserRuleContext>> collectors = new HashMap<>();


    public VisitorDispatcher(VisitorInput input) {
        super(input.tokens(), input.file());

        state = new CompilerState(input.symbolTable(), this);
        worker = new Worker(this);

        final List<Collector<? extends ParserRuleContext>> collectorsList = List.of(
                new DeclarationCollector(this),
                new ParameterCollector(this)
        );

        final List<Convertor<? extends ParserRuleContext>> convertorsList = List.of(
                new TypeSpecifierConvertor(this),

                new DeclarationConvertor(this),

                new PostfixExpressionConvertor(this),
                new PrimaryExpressionConvertor(this),
                new TernaryOperatorConvertor(this),

                new FlagsConvertor(this),
                new LambdaConvertor(this),
                new SwitchExpressionConvertor(this),

                new SimpleDeclarationConvertor(this),
                new FunctionDefinitionConvertor(this),
                new CustomDeclSpecConvertor(this),
                new SuperstructMemberConvertor(this),
                new ParameterTypeListConvertor(this),

                new SuperstructInterfaceConvertor(this),
                new SuperstructConvertor(this),

                new AssignmentConvertor(this),

                new TemplateDispatchConvertor(this),
                new TemplateDefinitionConvertor(this)
        );

        for (final Collector<? extends ParserRuleContext> collector : collectorsList) {
            if (collectors.put(collector.getContextClass(), collector) != null) {
                throw new IllegalStateException("Duplicate collector found for " + collector.getContextClass());
            }
        }

        for (final Convertor<? extends ParserRuleContext> convertor : convertorsList) {
            if (convertors.put(convertor.getContextClass(), convertor) != null) {
                throw new IllegalStateException("Duplicate convertor found for " + convertor.getContextClass());
            }
        }
    }


    @Override
    public TypedExpression visit(ParseTree tree) {
        if (!(tree instanceof ParserRuleContext prc)) {
            return visitSuper(tree);
        }

        final Class<? extends ParserRuleContext> treeClass = prc.getClass();

        final TypedExpression result;
        if (convertors.containsKey(treeClass)) {
            result = applyConvertor(convertors.get(treeClass), prc);
        } else {
            result = visitSuper(tree);
        }

        if (collectors.containsKey(treeClass)) {
            applyCollector(collectors.get(treeClass), prc);
        }

        return result;
    }

    @Override
    public TypedExpression visitTerminal(TerminalNode node) {
        return TypedExpression.nonSuperstruct(_visitTerminal(node));
    }

    private String _visitTerminal(TerminalNode node) {
        if (node.getSymbol().getType() == SSCParser.Identifier && terminalReplacements.containsKey(node)) {
            return terminalReplacements.get(node);
        }

        return switch (node.getSymbol().getType()) {
            case SSCParser.Identifier -> {
                final String text = node.getText();
                if (replacementsStack.isEmpty()) {
                    yield text;
                }
                for (final ReplacementsFrame frame : replacementsStack) {
                    if (frame.containsKey(text)) {
                        yield frame.get(text);
                    }
                }
                yield text;
            }

            case SSCParser.Pure,
                 SSCParser.Classwide,
                 SSCParser.Private,
                 SSCParser.CopyPass,
                 SSCParser.Manual,
                 Token.EOF -> "";

            case SSCParser.Superstruct -> "struct";
            case SSCParser.FlagsSet -> "enum";

            case SSCParser.Nulptr -> "nullptr";

            default -> node.getText();
        };
    }

    public TypedExpression visitSuper(ParseTree tree) {
        return super.visit(tree);
    }

    private <T extends ParserRuleContext> TypedExpression applyConvertor(
            final Convertor<T> convertor,
            final ParserRuleContext ctx
    ) {
        final Class<T> cnvClass = convertor.getContextClass();

        if (ctx.getClass() != cnvClass)
            throw new AssertionError("Trying to convert '"
                                     + ctx.getClass() + "' using convertor of class '" + cnvClass + "'");

        return convertor.convert(cnvClass.cast(ctx));
    }

    private <T extends ParserRuleContext> void applyCollector(
            final Collector<T> collector,
            final ParserRuleContext ctx
    ) {
        final Class<T> cnvClass = collector.getContextClass();
        final Class<? extends ParserRuleContext> ctxClass = ctx.getClass();

        if (ctxClass != cnvClass)
            throw new AssertionError("Trying to collect '"
                                     + ctxClass + "' using collector of class '" + cnvClass + "'");

        collector.collect(
                cnvClass.cast(ctx)
        );
    }

    @Override
    public TypedExpression visitCompilationUnit(SSCParser.CompilationUnitContext ctx) {
        final TypedExpression compilationUnit = super.visitCompilationUnit(ctx);

        // here is the end of the compilation process
        if (!externalDeclarations.before().isEmpty() ||
            !externalDeclarations.after().isEmpty()
        ) {
            throw new IllegalStateException("There are still external declarations to be emitted");
        }

        if (!toInjectWithThis.isEmpty()) {
            Main.logger.printDebug("There are still some parameter-type-lists which haven't been visited");
        }

        return compilationUnit;
    }

    @Override
    public TypedExpression visitExternalDeclaration(SSCParser.ExternalDeclarationContext ctx) {
        // visit first
        final String external = visitChildren(ctx).expression();

        final StringJoiner joiner = new StringJoiner("\n", "\n", "\n");

        processDirectives(ctx, joiner);

        externalDeclarations.before().dumpTo(joiner);
        joiner.add(external);
        externalDeclarations.after().dumpTo(joiner);

        return TypedExpression.nonSuperstruct(joiner.toString());
    }


    private static final Pattern LINE_DIRECTIVE_PATTERN = Pattern.compile(
            "^\\s*#\\s*(?:line\\s+)?(?<num>\\d+)(?:\\s+\"(?<file>(?:\\\\.|[^\"\\\\])*)\")?(?:\\s+(?<flags>.*))?\\s*$"
    );

    private String currentFilenameFromDirectives = null;
    private boolean hasAlreadyPushedPragma = false;

    public void processDirectives(SSCParser.ExternalDeclarationContext ctx, StringJoiner joiner) {
        final List<Token> tokensToLeft = tokens.getHiddenTokensToLeft(
                ctx.getStart().getTokenIndex(),
                SSCLexer.LINEDIRECTIVECHANNEL
        );

        if (tokensToLeft == null || tokensToLeft.isEmpty()) {
            return;
        }

        final Token lastDirectiveBeforeThisDecl = tokensToLeft.getLast();
        final String rawText = lastDirectiveBeforeThisDecl.getText();

        final Matcher matcher = LINE_DIRECTIVE_PATTERN.matcher(rawText);
        if (!matcher.matches()) {
            return;
        }

        final String num = matcher.group("num");
        final String parsedFile = matcher.group("file");
        final String flags = matcher.group("flags");
        final boolean isSystemHeader = Arrays.asList(flags.split(" ")).contains("3");

        // Update activeFilename only if the directive actually specified one
        if (parsedFile != null) {
            currentFilenameFromDirectives = parsedFile;
        }

        if (isSystemHeader && !hasAlreadyPushedPragma) {
            joiner.add("#pragma GCC diagnostic push");
            joiner.add("#pragma GCC diagnostic ignored \"-Wunused\"");
            joiner.add("#pragma GCC diagnostic ignored \"-Wpedantic\"");
            hasAlreadyPushedPragma = true;
        } else if (!isSystemHeader && hasAlreadyPushedPragma) {
            joiner.add("#pragma GCC diagnostic pop");
            hasAlreadyPushedPragma = false;
        }

        if (currentFilenameFromDirectives != null) {
            joiner.add("#line " + num + " \"" + currentFilenameFromDirectives + "\"");
        } else {
            joiner.add("#line " + num);
        }
    }

    @Override
    public TypedExpression visitCompoundStatement(SSCParser.CompoundStatementContext ctx) {
        state.pushScope("<compound statement in "
                        + getCurrentFunctionName().map(CompilerState.FunctionName::pretty).orElse("(no function)")
                        + ">");
        final var s = super.visitCompoundStatement(ctx);
        state.popScope();

        return s;
    }

    @Override
    public TypedExpression visitBlockItem(SSCParser.BlockItemContext ctx) {
        final TypedExpression s = super.visitBlockItem(ctx);

        final StringJoiner joiner = new StringJoiner(System.lineSeparator());
        blockItems.before().dumpTo(joiner, Util.Text.INDENT);
        joiner.add(s.expression());
        blockItems.after().dumpTo(joiner, Util.Text.INDENT);

        return TypedExpression.nonSuperstruct(joiner.toString());
    }

    /* ==== DATA ==== */


    /// Used only in {@link VisitorDispatcher#pushFunction(String, String, ParserRuleContext)}
    private final Map<String, ParserRuleContext> _functionDefinitions = new HashMap<>();

    /**
     * Pushes a new function stack
     *
     * @param prettyName    Pretty function name (for debug printing and `__func__` replacement)
     * @param canonicalName Canonical function name (the name that gets emitted)
     * @param functionCtx   Context of the function used in error messages -- thrown if name is duplicate.
     *                      Context may be null if it is certain that function name is not duplicate (e.g. lambda functions)
     */
    public void pushFunction(
            @Nullable String prettyName,
            String canonicalName,
            @Nullable ParserRuleContext functionCtx
    ) {
        if (canonicalName != null && _functionDefinitions.containsKey(canonicalName)) {
            throw getSSCCallbackException(
                    "Duplicate function name: '" + canonicalName + "'",
                    functionCtx, _functionDefinitions.get(canonicalName)
            );
        }

        state.functionStack().push(
                new CompilerState.FunctionName(prettyName, canonicalName)
        );
        state.pushScope(canonicalName);
        _functionDefinitions.put(canonicalName, functionCtx);
    }

    public void popFunction() {
        state.popScope();
        state.functionStack().poll();
    }

    public Optional<CompilerState.FunctionName> getCurrentFunctionName() {
        return Optional.ofNullable(state.functionStack().peek());
    }


    @Override
    public void debugPrintDump() {
        Main.logger.printDebug("");
        Main.logger.printDebug("Dumping debug info...");

        Main.logger.printDebug("Global superstructs:");
        // TODO
        for (final SuperStruct ss : state.visibleSuperstructs()) {
            Main.logger.printDebug("\t" + ss);
        }

        Main.logger.printDebug("Templates:");
        for (final Map.Entry<String, Template> entry : state.templates().entrySet()) {
            Main.logger.printDebug(() -> "\t" + entry.getValue());
        }

        Main.logger.printDebug("Debug dump complete");
    }


    public void pushReplacementsFrame() {
        pushReplacementsFrame(new ReplacementsFrame());
    }

    public void pushReplacementsFrame(ReplacementsFrame frame) {
        replacementsStack.push(frame);
    }

    public void popReplacementsFrame() {
        replacementsStack.pop();
    }

    public ReplacementsFrame peekReplacementsFrame() {
        return replacementsStack.peek();
    }

    public List<ReplacementsFrame> getReplacementsStack() {
        return List.copyOf(replacementsStack);
    }


    public void addReplacements(Map<String, String> typeArgMap) {
        assert replacementsStack.peek() != null;
        replacementsStack.peek().putAll(typeArgMap);
    }


    /// Replaces that specific node with the other argument when visiting next
    public void addTerminalReplacement(TerminalNode node, String replacement) {
        terminalReplacements.put(node, replacement);
    }

    public void removeTerminalReplacement(TerminalNode node) {
        terminalReplacements.remove(node);
    }

    public void addParameterTypeListToInjectWithSelfReference(SSCParser.ParameterTypeListContext ctx) {
        toInjectWithThis.add(ctx);
    }

    public void removeParameterTypeListFromInjectionSet(SSCParser.ParameterTypeListContext ctx) {
        toInjectWithThis.remove(ctx);
    }

    public boolean parameterTypeListShouldBeInjected(SSCParser.ParameterTypeListContext ctx) {
        return toInjectWithThis.contains(ctx);
    }
}
