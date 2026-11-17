package cz.mipit.sscc.ssc.compiler.visitors.collectors;

import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import org.antlr.v4.runtime.ParserRuleContext;

import java.util.List;

public final class VariableCollection {
    private VariableCollection() { /* utility class */ }

    public static List<Collector<? extends ParserRuleContext>> collectors(final VisitorDispatcher dis) {
        return List.of(
                new DeclarationCollector(dis),
                new ParameterCollector(dis)
        );
    }
}
