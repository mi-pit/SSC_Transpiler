package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.RuleContext;

import java.util.stream.Collectors;

public class TemplateDefinitionConvertor extends Convertor<SSCParser.TemplateDefinitionContext> {
    public TemplateDefinitionConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.TemplateDefinitionContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.TemplateDefinitionContext ctx) {
        collect(ctx);
        return TypedExpression.empty(); // templates only exist when called
    }

    private void collect(SSCParser.TemplateDefinitionContext ctx) {
        Main.logger.printDebug("Found template definition");

        final String name = parseRawName(dispatcher, ctx);
        Main.logger.printDebug("\tName: " + name);

        if (!dispatcher.state.templates().containsKey(name)) {
            Main.logger.printDebug("\tTemplate '" + name + "' does not exist yet; creating new template.");
            final Template thisTmpl = new Template(name, ctx, dispatcher);

            Main.logger.printDebug(() -> "\t" + thisTmpl);
            final String tmplName = thisTmpl.name();

            dispatcher.state.templates().put(tmplName, thisTmpl);
            return;
        }

        final Template definedBefore = dispatcher.state.templates().get(name);
        if (definedBefore.contexts().isEmpty()) {
            throw new IllegalStateException("Template '" + name + "' has no contexts, yet it exists");
        }

        Main.logger.printDebug("Template with name \"" + name + "\" has been seen before. Trying to see if it's valid...");
        final boolean justFinishingSSDefinition;
        if (definedBefore.contexts().size() > 1) {
            Main.logger.printDebug(() ->
                    "\tPreviously defined in too many contexts: \""
                    + definedBefore.contexts().stream().map(RuleContext::getText).collect(Collectors.joining(", "))
                    + "\""
            );
            justFinishingSSDefinition = false;
        } else if (definedBefore.contexts().getFirst().superStructInterface() == null) {
            Main.logger.printDebug("\tPrevious context was not a superstruct interface");
            justFinishingSSDefinition = false;
        } else if (ctx.superStructSpecifier() == null) {
            Main.logger.printDebug("\tCurrent context is not a superstruct specifier");
            justFinishingSSDefinition = false;
        } else {
            Main.logger.printDebug("\tTemplate definition is valid in this context, continuing...");
            justFinishingSSDefinition = true;
        }

        if (!justFinishingSSDefinition) {
            throw dispatcher.getSSCCallbackException(
                    "Template '" + name + "' already exists",
                    ctx,
                    definedBefore.contexts().getFirst()
            );
        }

        definedBefore.addContext(ctx);
    }

    public static String parseRawName(
            final VisitorDispatcher dispatcher,
            SSCParser.TemplateDefinitionContext templateDefinitionContext
    ) {
        if (templateDefinitionContext.functionDefinition() != null) {
            final SSCParser.DeclaratorContext shallowDeclarator = templateDefinitionContext
                    .functionDefinition()
                    .simpleDeclaration()
                    .declarator();
            return dispatcher.getLiteral(
                    SSCCUtil.deepestDeclarator(shallowDeclarator)
                            .directDeclarator()
                            .Identifier()
            );
        }
        if (templateDefinitionContext.superStructInterface() != null) {
            // superStructInterface : Superstruct Identifier Interface '{' (functionHeader ';')+ '}'
            return dispatcher.getLiteral(
                    templateDefinitionContext
                            .superStructInterface()
                            .Identifier()
            );
        }
        if (templateDefinitionContext.superStructSpecifier() != null) {
            // TODO: parse directDeclarator: (declarator)
            //  (not just here)

            return dispatcher.getLiteral(
                    templateDefinitionContext
                            .superStructSpecifier()
                            .Identifier()
            );
        }

        throw new IllegalStateException("Template definition context must be a function, ss-interface or declaration");
    }
}
