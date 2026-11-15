package cz.mipit.sscc.ssc.compiler.data.ss;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;

public class TemplateMethod {
    private final Template template;
    private final FunctionSSCData metadata;

    public TemplateMethod(
            final Template template
    ) {
        assert template.contexts().size() == 1;

        final SSCParser.FunctionDefinitionContext ctx = template.contexts().getFirst().functionDefinition();

        this.template = template;
        this.metadata = FunctionSSCData.fromContext(ctx);
    }

    public Template template() {
        return template;
    }

    public FunctionSSCData metadata() {
        return metadata;
    }

    public String name() {
        return template.name();
    }
}
