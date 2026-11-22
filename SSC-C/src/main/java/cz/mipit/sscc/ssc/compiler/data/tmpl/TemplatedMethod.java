package cz.mipit.sscc.ssc.compiler.data.tmpl;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;

public record TemplatedMethod(SuperStruct superstruct, SSCParser.TemplateDefinitionContext definitionContext) {
    public TemplatedMethod {
        if (definitionContext.functionDefinition() == null) {
            throw new IllegalArgumentException("Template definition must not be null");
        }
    }
}
