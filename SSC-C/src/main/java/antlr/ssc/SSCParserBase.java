package antlr.ssc;

import cz.mipit.sscc.args.SSCCOptions;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenStream;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public abstract class SSCParserBase extends Parser {
    private final SymbolTable symbolTable = new SymbolTable();

    private final boolean debug;
    private final boolean outputSymbolTable;
    private final boolean outputAppliedOccurrences;
    private final Set<String> noSemantics;

    // List of all semantic function names
    private static final String[] ALL_SEMANTIC_FUNCTIONS = {
            "IsAlignmentSpecifier",
            "IsAtomicTypeSpecifier",
            "IsAttributeDeclaration",
            "IsAttributeSpecifier",
            "IsAttributeSpecifierSequence",
            "IsDeclaration",
            "IsDeclarationSpecifier",
            "IsTypeSpecifierQualifier",
            "IsEnumSpecifier",
            "IsFunctionSpecifier",
            "IsStatement",
            "IsStaticAssertDeclaration",
            "IsStorageClassSpecifier",
            "IsStructOrUnionSpecifier",
            "IsTypedefName",
            "IsTypeofSpecifier",
            "IsTypeQualifier",
            "IsTypeSpecifier",
            "IsCast",
            "IsNullStructDeclarationListExtension"
    };

    protected SSCParserBase(TokenStream input) {
        super(input);
        // Get options from system property
        String cmdLine = System.getProperty("sun.java.command");
        String[] args = cmdLine != null ? cmdLine.split("\\s+") : new String[0];
        noSemantics = parseNoSemantics(args);
        debug = hasArg(args, SSCCOptions.OPTSTR_ANTLR_DEBUG);
        outputSymbolTable = hasArg(args, SSCCOptions.OPTSTR_OUTPUT_SYMBOL_TABLE);
        outputAppliedOccurrences = hasArg(args, "--output-applied-occurrences");
    }

    private static boolean hasArg(String[] args, String arg) {
        for (final String a : args) {
            if (a.equals(arg)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> parseNoSemantics(String[] args) {
        final Set<String> result = new HashSet<>();
        for (String a : args) {
            if (!a.toLowerCase().startsWith("--no-semantics")) {
                continue;
            }

            final int eqIndex = a.indexOf('=');
            if (eqIndex == -1) {
                // --no-semantics without value: disable all semantic functions
                result.addAll(Arrays.asList(ALL_SEMANTIC_FUNCTIONS));
                continue;
            }

            // --no-semantics=Func1,Func2,...
            final String value = a.substring(eqIndex + 1);
            final String[] funcs = value.split(",");
            Arrays.stream(funcs)
                    .map(String::trim)
                    .forEach(result::add);
        }
        return result;
    }

    public boolean IsAlignmentSpecifier() {
        if (noSemantics.contains("IsAlignmentSpecifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsAlignmentSpecifier " + lt1);

        final Symbol resolved = resolveWithOutput(lt1);
        final boolean result;
        if (resolved == null) {
            result = false;
        } else {
            result = resolved.getClassification().contains(TypeClassification.AlignmentSpecifier_);
        }
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsAtomicTypeSpecifier() {
        if (noSemantics.contains("IsAtomicTypeSpecifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsAtomicTypeSpecifier " + lt1);

        final Symbol resolved = resolveWithOutput(lt1);
        final boolean result = resolved != null
                               && resolved.getClassification().contains(TypeClassification.AtomicTypeSpecifier_);

        debugPrintln(" " + result);
        return result;
    }

    public boolean IsAttributeDeclaration() {
        if (noSemantics.contains("IsAttributeDeclaration"))
            return true;
        return IsAttributeSpecifierSequence();
    }

    public boolean IsAttributeSpecifier() {
        if (noSemantics.contains("IsAttributeSpecifier"))
            return true;
        final Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsAttributeSpecifier " + lt1);

        final boolean result = lt1.getType() == SSCLexer.LeftBracket;
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsAttributeSpecifierSequence() {
        if (noSemantics.contains("IsAttributeSpecifierSequence"))
            return true;
        return IsAttributeSpecifier();
    }

    public boolean IsDeclaration() {
        if (noSemantics.contains("IsDeclaration"))
            return true;
        debugPrintln("IsDeclaration");

        final boolean result = IsDeclarationSpecifier()
                               || IsAttributeSpecifierSequence()
                               || IsStaticAssertDeclaration()
                               || IsAttributeDeclaration();
        debugPrintln("IsDeclaration " + result);
        return result;
    }

    public boolean IsDeclarationSpecifier() {
        if (noSemantics.contains("IsDeclarationSpecifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrintln("IsDeclarationSpecifier " + lt1);

        final boolean result = IsStorageClassSpecifier()
                               || IsTypeSpecifierQualifier()
                               || IsFunctionSpecifier()
                               || IsAlignmentSpecifier();
        debugPrintln("IsDeclarationSpecifier " + result + " for " + lt1);
        return result;
    }

    public boolean IsTypeSpecifierQualifier() {
        if (noSemantics.contains("IsTypeSpecifierQualifier"))
            return true;
        debugPrintln("IsDeclarationSpecifier");

        final boolean result = IsTypeQualifier()
                               || IsAlignmentSpecifier()
                               || IsTypeSpecifier();

        debugPrintln("IsDeclarationSpecifier " + result);
        return result;
    }

    public boolean IsEnumSpecifier() {
        if (noSemantics.contains("IsEnumSpecifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsEnumSpecifier " + lt1);

        final Symbol resolved = resolveWithOutput(lt1);

        boolean result = resolved != null && resolved.getClassification().contains(TypeClassification.EnumSpecifier_);
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsFunctionSpecifier() {
        if (noSemantics.contains("IsFunctionSpecifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsFunctionSpecifier " + lt1);
        Symbol resolved = resolveWithOutput(lt1);

        final boolean result;
        if (resolved == null) {
            result = false;
        } else {
            result = resolved.getClassification().contains(TypeClassification.FunctionSpecifier_);
        }
        debugPrintln("IsFunctionSpecifier " + result);
        return result;
    }

    public boolean IsStatement() {
        if (noSemantics.contains("IsStatement"))
            return true;
        Token t1 = this.getInputStream().LT(1);
        Token t2 = this.getInputStream().LT(2);
        debugPrintln("IsStatement1 " + t1);
        debugPrintln("IsStatement2 " + t2);
        if (t1.getType() == SSCLexer.Identifier && t2.getType() == SSCLexer.Colon) {
            debugPrint("IsStatement3 true");
            return true;
        }

        final boolean result = !IsDeclaration();
        debugPrintln("IsStatement " + result);
        return result;
    }

    public boolean IsStaticAssertDeclaration() {
        if (noSemantics.contains("IsStaticAssertDeclaration"))
            return true;
        Token token = this.getInputStream().LT(1);
        debugPrint("IsStaticAssertDeclaration " + token);
        final boolean result = token.getType() == SSCLexer.Static_assert;
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsStorageClassSpecifier() {
        if (noSemantics.contains("IsStorageClassSpecifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsStorageClassSpecifier " + lt1);
        Symbol resolved = resolveWithOutput(lt1);

        final boolean result;
        if (resolved == null) {
            result = false;
        } else {
            result = resolved.getClassification().contains(TypeClassification.StorageClassSpecifier_);
        }

        debugPrintln(" " + result);
        return result;
    }

    public boolean IsStructOrUnionSpecifier() {
        if (noSemantics.contains("IsStructOrUnionSpecifier"))
            return true;
        Token token = this.getInputStream().LT(1);
        debugPrint("IsStructOrUnionSpecifier " + token);

        boolean result = token.getType() == SSCLexer.Struct ||
                         token.getType() == SSCLexer.Union ||
                         token.getType() == SSCLexer.Superstruct;
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsTypedefName() {
        if (noSemantics.contains("IsTypedefName"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsTypedefName " + lt1);
        Symbol resolved = resolveWithOutput(lt1);

        // Assume typedef if symbol is not classified as these
        boolean result = resolved != null
                         && !resolved.getClassification().contains(TypeClassification.Variable_)
                         && !resolved.getClassification().contains(TypeClassification.Function_)
                         && !resolved.getClassification().contains(TypeClassification.TemplateTypeSpecifier_) // treat these differently
                         && symbolTable.typedefs.containsKey(lt1.getText());

        debugPrintln(" " + result);
        return result;
    }

    public boolean IsTypeofSpecifier() {
        if (noSemantics.contains("IsTypeofSpecifier"))
            return true;
        Token token = this.getInputStream().LT(1);
        debugPrint("IsTypeofSpecifier " + token);
        final boolean result = token.getType() == SSCLexer.Typeof ||
                               token.getType() == SSCLexer.Typeof_unqual;
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsTypeQualifier() {
        if (noSemantics.contains("IsTypeQualifier"))
            return true;
        Token lt1 = this.getInputStream().LT(1);
        debugPrint("IsTypeQualifier " + lt1);
        Symbol resolved = resolveWithOutput(lt1);
        final boolean result =
                resolved != null && resolved.getClassification().contains(TypeClassification.TypeQualifier_);
        debugPrintln(" " + result);
        return result;
    }

    public boolean IsTypeSpecifier() {
        if (noSemantics.contains("IsTypeSpecifier"))
            return true;
        final Token lt1 = this.getInputStream().LT(1);
        final Optional<Token> possibleDoubleColon = getPossibleDoubleColon();
        debugPrint("IsTypeSpecifier " + lt1);

        final Symbol resolved = resolveWithOutput(lt1);

        final boolean isExplicitlyTypeSpecifier =
                resolved != null
                && resolved.getClassification().contains(TypeClassification.TypeSpecifier_);

        final boolean isMetaMethodCall = possibleDoubleColon
                .map(Token::getText)
                .map("::"::equals)
                .orElse(false);

        if (isExplicitlyTypeSpecifier && !isMetaMethodCall) {
            debugPrintln(" true");
            return true;
        }

        debugPrintln(" not explicitly... maybe one of these:");
        final boolean result = IsAtomicTypeSpecifier()
                               || IsStructOrUnionSpecifier()
                               || IsEnumSpecifier()
                               || IsTypedefName()
                               || IsTypeofSpecifier()
                               || IsTemplateTypeSpecifier();

        debugPrintln("> IsTypeSpecifier = " + result);

        return result;
    }

    private Optional<Token> getPossibleDoubleColon() {
        int index = 2;
        final Token lt2 = this.getInputStream().LT(index++);
        final boolean inTemplateBrackets = lt2.getType() == SSCLexer.Less;
        boolean justLeftTemplate = false;
        for (Token tok = lt2; tok != null; tok = this.getInputStream().LT(index++)) {
            final int tokType = tok.getType();
            if (tokType == SSCLexer.DoubleColon) {
                return Optional.of(tok);
            }
            if (justLeftTemplate || !inTemplateBrackets) {
                return Optional.empty();
            }
            if (tokType == SSCLexer.Greater) {
                justLeftTemplate = true;
            }
        }
        return Optional.empty();
    }

    // SSC
    public boolean IsTemplateTypeSpecifier() {
        final Token lt1 = this.getInputStream().LT(1);

        debugPrint("IsTemplateTypeSpecifier " + lt1);

        final Symbol resolved = resolveWithOutput(lt1);
        if (resolved == null) {
            debugPrintln(" false (did not find any matching symbol)");
            return false;
        }

        final boolean result = resolved.getClassification().contains(TypeClassification.TemplateTypeSpecifier_);
        debugPrintln(" " + result);
        return result;
    }

    // SSC
    public void EnterTemplate() {
        if (!(this.getContext() instanceof SSCParser.TemplateDefinitionContext tmplDefCtx)) {
            return;
        }
        debugPrintln("Entering template function definition");

        for (final TerminalNode identifier : tmplDefCtx.templateHeader().templateTypes().Identifier()) {
            final String identifierText = identifier.getText();

            final Symbol symbol = new Symbol();
            symbol.setName(identifierText);
            symbol.setClassification(new HashSet<>(List.of(
                    TypeClassification.TemplateTypeSpecifier_,
                    TypeClassification.TypeSpecifier_
            )));

            symbolTable.define(symbol);
            debugPrintln("New template type specifier defined: '" + identifierText + "'\t// " + symbol);
        }
    }

    public void RegisterSuperstructAsType() {
        debugPrintln("Registering superstruct");
        final ParserRuleContext context = this.getContext();
        final TerminalNode identifier;
        if (context instanceof SSCParser.SuperStructSpecifierContext ssSpecCtx) {
            identifier = ssSpecCtx.Identifier();
        } else if (context instanceof SSCParser.SuperStructInterfaceContext ssItfcCtx) {
            identifier = ssItfcCtx.Identifier();
        } else {
            return;
        }

        registerIdentifierAsType(identifier);
    }

    public void RegisterFunction() {
        try {
            debugPrintln("Registering superstruct");
            final ParserRuleContext context = this.getContext();
            final SSCParser.SimpleDeclarationContext simple =
                    context instanceof SSCParser.SimpleDeclarationContext sd ? sd
                            : context instanceof SSCParser.FunctionDefinitionContext fn ? fn.simpleDeclaration()
                            : null;
            if (simple == null) {
                return;
            }

            final TerminalNode identifier = SSCCUtil.getIdentifierFromDeclarator(simple.declarator());
            if (identifier == null) {
                return;
            }

            final Symbol symbol = new Symbol();
            symbol.setName(identifier.getText());
            symbol.setClassification(new HashSet<>(List.of(TypeClassification.Function_)));

            symbolTable.define(symbol);
        } catch (NullPointerException npe) {
            debugPrintln("> failed: caught NullPointerException: " + npe.getMessage());
        }
    }

    private void registerIdentifierAsType(TerminalNode identifier) {
        final TerminalNode ident = identifier;
        final String identifierText = ident.getText();

        SourceLocation loc = getSourceLocation(identifier.getSymbol());
        final Symbol symbol = createSymbol(identifierText, List.of(TypeClassification.TypeSpecifier_), loc);
        symbolTable.define(symbol);
    }

    public void EnterDeclaration() {
        debugPrintln("EnterDeclaration");
        ParserRuleContext context = this.getContext();
        if (context == null) {
            return;
        }

        do {
            if (context instanceof SSCParser.FunctionDefinitionContext funcdefCtx) {
                SSCParser.DeclaratorContext de = funcdefCtx.simpleDeclaration().declarator();
                if (de == null || de.directDeclarator() == null || de.directDeclarator().Identifier() == null) {
                    continue;
                }
                addFunctionSymbol(de.directDeclarator());
                return;
            }

            if (!(context instanceof SSCParser.DeclarationContext declarationCtx)) {
                continue;
            }

            final SSCParser.DeclarationSpecifiersContext declSpecsCtx = declarationCtx.declarationSpecifiers();
            if (declSpecsCtx == null) {
                continue;
            }
            final List<SSCParser.DeclarationSpecifierContext> declSpecsLs = declSpecsCtx.declarationSpecifier();

            // Declare any typeSpecifiers that declare something.
            for (final SSCParser.DeclarationSpecifierContext ds : declSpecsLs) {
                if (ds == null || ds.typeSpecifier() == null) {
                    continue;
                }

                final SSCParser.StructOrUnionSpecifierContext sous = ds.typeSpecifier().structOrUnionSpecifier();
                if (sous == null || sous.Identifier() == null) {
                    continue;
                }

                final Token idToken = sous.Identifier().getSymbol();
                final String id = idToken.getText();
                if (id == null) {
                    continue;
                }

                debugPrintln("New symbol Declaration1 Declarator " + id);
                final Symbol symbol = new Symbol();
                symbol.setName(id);

                symbol.setClassification(
                        new HashSet<>(List.of(TypeClassification.TypeSpecifier_))
                );

                final SourceLocation loc = getSourceLocation(idToken);
                symbol.setDefinedFile(loc.file);
                symbol.setDefinedLine(loc.line);
                symbol.setDefinedColumn(loc.column);

                symbolTable.define(symbol);
            }

            final SSCParser.InitDeclaratorListContext initDeclaratorListCtx = declarationCtx.initDeclaratorList();
            if (initDeclaratorListCtx == null) {
                continue;
            }
            final List<SSCParser.InitDeclaratorContext> initDeclLs = initDeclaratorListCtx.initDeclarator();

            if (initDeclLs == null) {
                continue;
            }

            final boolean isTypedef = SSCCUtil.declarationSpecifiersContainStorageClass(
                    declSpecsLs,
                    SSCParser.StorageClassSpecifierContext::Typedef
            );

            for (final SSCParser.InitDeclaratorContext id : initDeclLs) {
                final Token idToken = getDeclarationToken(
                        Optional.ofNullable(id)
                                .map(SSCParser.InitDeclaratorContext::declarator)
                                .orElse(null)
                );
                if (idToken == null) {
                    continue;
                }

                final String identifier = idToken.getText();
                final SourceLocation loc = getSourceLocation(idToken);
                final Symbol symbol = createSymbol(
                        identifier,
                        List.of(isTypedef
                                ? TypeClassification.TypeSpecifier_
                                : TypeClassification.Variable_),
                        loc
                );

                symbolTable.define(symbol);
                debugPrintln("New symbol Declaration2 Declarator " + symbol);

                if (!isTypedef) {
                    continue;
                }

                final SSCParser.DeclaratorContext declaratorCtx = id.declarator();

                // creates a list of strings
                final Stream<String> declSpecsAsStrings = declSpecsLs
                        .stream()
                        .filter(declSpec ->
                                declSpec.storageClassSpecifier() == null
                                || declSpec.storageClassSpecifier().Typedef() == null)
                        .map(RuleContext::getText)
                        .flatMap(name -> {
                            final List<String> typedef = symbolTable.typedefs.get(name);
                            if (typedef == null)
                                return Stream.of(name);
                            return typedef.stream();
                        });
                final Stream<String> declaratorAsStrings = declaratorCtx
                        .pointer()
                        .stream()
                        .map(RuleContext::getText);

                final List<String> typeString = Stream.concat(declSpecsAsStrings, declaratorAsStrings).toList();

                symbolTable.typedefs.put(identifier, typeString);
            }
        } while ((context = context.getParent()) != null);
    }

    private static Symbol createSymbol(String text, List<TypeClassification> cl, SourceLocation loc) {
        final Symbol symbol = new Symbol();
        symbol.setName(text);
        final HashSet<TypeClassification> classSet = new HashSet<>(cl);
        symbol.setClassification(classSet);
        symbol.setDefinedFile(loc.file);
        symbol.setDefinedLine(loc.line);
        symbol.setDefinedColumn(loc.column);
        return symbol;
    }

    private void addFunctionSymbol(SSCParser.DirectDeclaratorContext dd) {
        final Token idToken = dd.Identifier().getSymbol();
        final String text = idToken.getText();
        final SourceLocation loc = getSourceLocation(idToken);

        final Symbol symbol = createSymbol(text, List.of(TypeClassification.Function_), loc);

        symbolTable.define(symbol);
        debugPrintln("New symbol Declarationf Declarator " + symbol);
    }

    private Token getDeclarationToken(SSCParser.DeclaratorContext y) {
        // Go down the root and find a declarator with Identifier.
        if (y == null) {
            return null;
        }

        // Check if this declarator has a direct declarator with an identifier
        SSCParser.DirectDeclaratorContext directDeclarator = y.directDeclarator();
        if (directDeclarator == null) {
            return null;
        }

        SSCParser.DeclaratorContext more = directDeclarator.declarator();
        Token token = getDeclarationToken(more);
        if (token != null) {
            return token;
        }

        if (directDeclarator.Identifier() != null) {
            return directDeclarator.Identifier().getSymbol();
        }

        return null;
    }

    // Define to return "true" because "gcc -c -std=c2x" accepts an empty
    // struct-declaration-list.
    public boolean IsNullStructDeclarationListExtension() {
        return true;
    }

    public void EnterScope() {
        debugPrintln("EnterScope");
        symbolTable.pushBlockScope();
    }

    public void ExitScope() {
        debugPrintln("ExitScope");
        symbolTable.popBlockScope();
    }

    public void LookupSymbol() {
        // Get the token that was just parsed (the Identifier)
        Token token = this.getInputStream().LT(-1);
        if (token == null)
            return;
        resolveWithOutput(token);
    }

    public void OutputSymbolTable() {
        if (outputSymbolTable) {
            System.err.println(symbolTable);
        }
    }

    private Symbol resolveWithOutput(Token token) {
        if (token == null)
            return null;
        String text = token.getText();
        Symbol resolved = symbolTable.resolve(text);
        if (outputAppliedOccurrences && resolved != null) {
            SourceLocation appliedLoc = getSourceLocation(token);
            System.err.println("Applied occurrence: " + text + " at " + appliedLoc.file + ":" + appliedLoc.line + ":" + appliedLoc.column +
                               " -> Defined at " + resolved.getDefinedFile() + ":" + resolved.getDefinedLine() + ":" + resolved.getDefinedColumn());
        }
        return resolved;
    }

    // Helper class to hold source location information
    private static class SourceLocation {
        String file;
        int line;
        int column;

        SourceLocation(String file, int line, int column) {
            this.file = file;
            this.line = line;
            this.column = column;
        }
    }

    // Compute source file, line, and column from a token, accounting for #line directives
    private SourceLocation getSourceLocation(Token token) {
        if (token == null) {
            return new SourceLocation("", 0, 0);
        }

        String fileName = "<unknown>";
        int line = token.getLine();
        int column = token.getCharPositionInLine();
        int lineAdjusted = line;

        CommonTokenStream ts = (CommonTokenStream) this.getInputStream();
        int ind = token.getTokenIndex();

        // Search back from token index to find last LineDirective
        for (int j = ind; j >= 0; j--) {
            Token t = ts.get(j);
            if (t == null)
                break;
            if (t.getType() != SSCLexer.LineDirective) {
                continue;
            }

            // Found it
            String txt = t.getText();
            String[] parts = txt.split("\\s+");
            if (parts.length < 3) {
                break;
            }

            int dirLine;
            try {
                dirLine = Integer.parseInt(parts[1]);
            } catch (NumberFormatException ex) {
                break;
            }

            int lineDirective = t.getLine();
            int lineDiff = line - lineDirective;
            lineAdjusted = lineDiff + dirLine - 1;
            fileName = parts[2].trim();
            // Remove quotes if present
            if (fileName.startsWith("\"") && fileName.endsWith("\"")) {
                fileName = fileName.substring(1, fileName.length() - 1);
            }
            break;
        }

        return new SourceLocation(fileName, lineAdjusted, column);
    }

    public boolean IsCast() {
        // Look for a cast.
        if (noSemantics.contains("IsCast"))
            return true;

        Token t1 = this.getInputStream().LT(1);
        Token t2 = this.getInputStream().LT(2);
        debugPrintln("IsCast1 " + t1);
        debugPrintln("IsCast2 " + t2);

        final boolean result;
        if (t1.getType() != SSCLexer.LeftParen) {
            result = false;
            debugPrint("No paren");
        } else if (t2.getType() != SSCLexer.Identifier) {
            // Assume typecast until otherwise.
            result = true;
        } else {
            // Check id.
            final Symbol resolved = resolveWithOutput(t2);
            if (resolved == null) {
                result = false;
                debugPrint("Couldn't resolve " + t2);
            } else {
                result = resolved.getClassification().contains(TypeClassification.TypeSpecifier_);
                debugPrint("Resolved classification: " + resolved.getClassification());
            }
        }

        debugPrintln("IsCast " + result);
        return result;
    }


    private void debugPrint(String msg) {
        if (this.debug) {
            System.out.print(msg);
        }
    }

    private void debugPrintln(String msg) {
        if (this.debug) {
            System.out.println(msg);
        }
    }


    public SymbolTable getSymbolTable() {
        return symbolTable;
    }
}
