package cz.mipit.sscc.ssc.compiler.visitors.fmt;

import cz.mipit.sscc.file.File;
import cz.mipit.sscc.ssc.compiler.visitors.BaseConvertorVisitor;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.tree.ParseTree;

public class FormattingConvertor extends BaseConvertorVisitor {
    public FormattingConvertor(CommonTokenStream tokens, File currentFile) {
        super(tokens, currentFile);
    }

    @Override
    public void debugPrintDump() {
    }

    @Override
    public TypedExpression visit(ParseTree node) {
        return null;
    }
}
