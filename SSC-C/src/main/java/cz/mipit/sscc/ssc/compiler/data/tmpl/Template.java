package cz.mipit.sscc.ssc.compiler.data.tmpl;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.collection.builder.ListBuilder;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;

public class Template {
    private final String name;
    private final List<SSCParser.TemplateDefinitionContext> contexts;

    private final VisitorDispatcher dispatcher;
    private final Optional<ReplacementsFrame> replacementsFrame;
    private final Optional<SuperStruct> superstruct;


    public Template(
            final String name,
            final SSCParser.TemplateDefinitionContext ctx,
            final VisitorDispatcher dispatcher
    ) {
        this.name = name;
        contexts = ListBuilder.with(ctx);

        this.dispatcher = dispatcher;

        replacementsFrame = Optional.ofNullable(dispatcher.peekReplacementsFrame());
        superstruct = dispatcher.state.currentSuperstruct();
    }

    public String name() {
        return name;
    }

    public List<SSCParser.TemplateDefinitionContext> contexts() {
        return List.copyOf(contexts);
    }

    public class Open implements AutoCloseable, Iterable<SSCParser.TemplateDefinitionContext> {
        private Open() {
            // 'enter template' must be BEFORE 'push superstruct'
            // otherwise, you might get errors like "Cannot use 'pure' declaration specifier outside of a superstruct"
            dispatcher.state.enterTemplate();
            replacementsFrame.ifPresent(dispatcher::pushReplacementsFrame);
            superstruct.ifPresent(ss -> dispatcher.state.pushSuperstruct(ss, null));
        }

        @Override
        public void close() {
            dispatcher.state.leaveTemplate();
            replacementsFrame.ifPresent(f -> dispatcher.popReplacementsFrame());
            superstruct.ifPresent(s -> dispatcher.state.popSuperstruct());
        }

        @Override
        public Iterator<SSCParser.TemplateDefinitionContext> iterator() {
            return contexts().iterator();
        }
    }

    public Open open() {
        return new Open();
    }

    public void addContext(SSCParser.TemplateDefinitionContext context) {
        if (contexts.size() != 1
            || contexts.getFirst().superStructInterface() == null
            || context.superStructSpecifier() == null) {
            throw new UnsupportedOperationException("Can only add ss-specifier to ss-interface");
        }

        contexts.add(context);
    }


    @Override
    public String toString() {
        final StringJoiner outer = new StringJoiner(" | ");
        for (SSCParser.TemplateDefinitionContext context : contexts) {
            final StringJoiner inner = new StringJoiner(", ");
            for (TerminalNode ident : context.templateHeader().templateTypes().Identifier()) {
                inner.add(ident.getText());
            }
            outer.add("'%s<%s>'".formatted(name, inner));
        }

        return "Template={" + outer + "}";
    }
}
