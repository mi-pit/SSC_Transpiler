package cz.mipit.sscc.ssc.compiler.data.tmpl;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;

public class TemplatedMethod {
    private final SuperStruct superstructOf;
    private final SSCParser.TemplateDefinitionContext tmplDefCtx;

    public TemplatedMethod(SuperStruct superstructOf, SSCParser.TemplateDefinitionContext tmplDefCtx) {
        this.superstructOf = superstructOf;
        this.tmplDefCtx = tmplDefCtx;
    }
}
