package cz.mipit.sscc.ssc.compiler.data.ss;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.tmpl.Template;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.ssc.compiler.visitors.convertors.TemplateDefinitionConvertor;
import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.Util;
import cz.mipit.sscc.util.annotations.NotNull;
import cz.mipit.sscc.util.annotations.Nullable;
import org.antlr.v4.runtime.ParserRuleContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

public class SuperStruct {
    protected enum WhereDefined {
        NOT_YET_DEFINED,
        BUILT_IN,
        INTERFACE,
        DEFINITION,
    }

    private final String name;
    private final String prettyName;

    private final List<Field> fields;
    private final List<SuperstructMethod> methods;
    private final List<Template> templates;

    private WhereDefined def;

    private String destructorName;
    private @Nullable SuperstructMethod destructor;

    private final List<ParserRuleContext> definitionContexts;

    public SuperStruct(
            @NotNull final String name,
            @NotNull final String prettyName
    ) {
        this.name = Objects.requireNonNull(name);
        this.prettyName = Objects.requireNonNull(prettyName);

        fields = new ArrayList<>();
        methods = new ArrayList<>();
        templates = new ArrayList<>();

        destructorName = null;
        destructor = null;

        def = WhereDefined.NOT_YET_DEFINED;
        definitionContexts = new ArrayList<>();
    }

    public void setDestructor(SuperstructMethod destructor) {
        if (destructorName != null)
            assert destructorName.equals(destructor.name());
        else
            destructorName = destructor.name();

        this.destructor = Objects.requireNonNull(destructor);
    }

    public void setDestructor(String name) {
        destructorName = Objects.requireNonNull(name);
    }

    public Optional<String> getDestructorQualifiedName() {
        if (destructorName != null) {
            return Optional.of(
                    this.qualifyName(destructorName)
            );
        }

        return Optional.empty();
    }


    public boolean isComplete() {
        return isDefined() && !fields.isEmpty();
    }

    public boolean isDefined() {
        return def != WhereDefined.NOT_YET_DEFINED;
    }


    public void setDefinedInInterface(SSCParser.SuperStructInterfaceContext ctx) {
        if (def != WhereDefined.NOT_YET_DEFINED) {
            throw new UnsupportedOperationException("Superstruct is already defined");
        }

        def = WhereDefined.INTERFACE;
        addDefinitionContext(ctx);
    }

    public void setDefinedInDefinition(SSCParser.SuperStructSpecifierContext ctx) {
        if (def != WhereDefined.NOT_YET_DEFINED) {
            throw new UnsupportedOperationException("Superstruct is already defined");
        }

        def = WhereDefined.DEFINITION;
        addDefinitionContext(ctx);
    }

    protected void setWhereDefined(WhereDefined whereDefined) {
        def = whereDefined;
    }

    public void addDefinitionContext(ParserRuleContext definitionContext) {
        definitionContexts.add(definitionContext);
    }

    public List<ParserRuleContext> definitionContexts() {
        return List.copyOf(definitionContexts);
    }


    public String qualifyName(String unqualifiedName) {
        return "__ssc_ss_" + this.name + "__" + unqualifiedName;
    }


    public String emitStructSpecifier() {
        return String.format("struct %s", name);
    }

    public String emitStructDefinition() {
        assert isComplete();

        final StringBuilder resultBuilder = new StringBuilder();

        resultBuilder.append(String.format("struct %s {%n", name()));
        for (Field field : fields()) {
            resultBuilder
                    /* do a little bit of formatting for mid-compilation error messages */
                    .append(Util.INDENT)
                    .append(field.getWhole())
                    .append(";")
                    .append(System.lineSeparator());
        }
        resultBuilder.append("}");

        return resultBuilder.toString();
    }

    public String emitMethodDeclarations() {
        final StringJoiner resultBuilder = new StringJoiner(System.lineSeparator());
        for (final SuperstructMethod fnDef : methods) {
            resultBuilder
                    .add(fnDef.header() + ";");
        }
        return resultBuilder.toString();
    }

    public String emitMethodDefinitions(
            BiFunction<String, ParserRuleContext, SSCTranspilerException> toThrowIfMethodIsNotDefined
    ) {
        final StringJoiner resultBuilder = new StringJoiner(System.lineSeparator());
        for (final SuperstructMethod fnDef : methods) {
            final Optional<String> def = fnDef.definition();

            if (def.isEmpty()) {
                throw toThrowIfMethodIsNotDefined.apply(fnDef.name(), fnDef.context());
            }

            resultBuilder.add(def.get());
        }

        if (destructorName != null && destructor == null)
            throw toThrowIfMethodIsNotDefined.apply(destructorName, definitionContexts.getFirst());

        return resultBuilder.toString();
    }

    public String name() {
        return name;
    }

    public String prettyName() {
        return prettyName;
    }

    public List<SuperstructMethod> methods() {
        return List.copyOf(methods);
    }

    public List<Field> fields() {
        return List.copyOf(fields);
    }

    public List<Template> templates() {
        return List.copyOf(templates);
    }

    public void declareMethod(SuperstructMethod fn) {
        if (fn.definition().isPresent()) {
            throw new IllegalStateException("Declaring a defined method");
        }
        methods.add(fn);
    }

    public void defineMethod(SuperstructMethod fn) {
        final String name = fn.name();
        assert name != null;

        if (destructor != null && destructor.name().equals(name)) {
            assert destructor.definition().isEmpty();
            destructor = fn;
        }

        for (int i = 0; i < methods.size(); i++) {
            final SuperstructMethod m = methods.get(i);
            if (name.equals(m.name())) {
                methods.set(i, fn);
                return;
            }
        }

        methods.add(fn);
    }

    public void addTemplate(
            final VisitorDispatcher dispatcher,
            final SSCParser.TemplateDefinitionContext ctx
    ) {
        templates.add(new Template(
                TemplateDefinitionConvertor.parseRawName(dispatcher, ctx),
                ctx,
                dispatcher
        ));
    }

    public void addField(Field field) {
        fields.add(field);
    }

    public Optional<SuperstructMethod> findMethod(final String methodName) {
        for (final SuperstructMethod func : this.methods()) {
            if (methodName.equals(func.name())) {
                return Optional.of(func);
            }
        }

        return Optional.empty();
    }

    public Optional<TemplateMethod> findTemplateMethod(final String methodName) {
        for (final Template template : templates) {
            if (methodName.equals(template.name())) {
                return Optional.of(
                        new TemplateMethod(template)
                );
            }
        }

        return Optional.empty();
    }

    public Optional<Field> findField(final String fieldName) {
        for (final Field field : fields()) {
            if (field.getName().equals(fieldName)) {
                return Optional.of(field);
            }
        }
        return Optional.empty();
    }


    @Override
    public String toString() {
        final String fields = this.fields.stream().map(Field::toString).collect(Collectors.joining("; "));
        final String methods = this.methods.stream().map(SuperstructMethod::toString).collect(Collectors.joining("; "));
        final String templates = this.templates.stream().map(Template::toString).collect(Collectors.joining("; "));
        final String destructor = getDestructorQualifiedName()
                .map(s -> " destructor='" + s + "'")
                .orElse("");
        return String.format(
                """
                        SuperStruct: '%s'%s
                            fields:  %s
                            methods: %s
                            tmpl methods: %s
                        """,
                name, destructor, fields, methods, templates
        );
    }
}
