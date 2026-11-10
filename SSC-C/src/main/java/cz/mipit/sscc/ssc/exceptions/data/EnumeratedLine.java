package cz.mipit.sscc.ssc.exceptions.data;

import cz.mipit.sscc.ssc.exceptions.SSCTranspilerException;
import cz.mipit.sscc.util.color.ConsoleColor;

import java.util.List;

import static cz.mipit.sscc.util.SSCCUtil.Text.getLineNumberLength;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.COLOR_DEFAULT;
import static java.lang.System.lineSeparator;

public record EnumeratedLine(int lineNumber, String line) {
    public static String formatLines(
            final List<EnumeratedLine> lines,
            final ConsoleColor codeColor
    ) {
        final StringBuilder sBuilder = new StringBuilder(256)
                .append(codeColor);

        final int fst = lines.getFirst().lineNumber();
        final int last = lines.getLast().lineNumber();
        if ((fst < 0) != (last < 0))
            throw new AssertionError();

        final String fmtstr = "%" + getLineNumberLength(fst, last) + "d";

        for (int i = 0; i < lines.size(); i++) {
            final EnumeratedLine line = lines.get(i);

            final String linenoFormatted = fst < 0
                    ? ""
                    : (String.format(fmtstr, line.lineNumber()) + SSCTranspilerException.LINENO_SEPARATOR);

            sBuilder.append(linenoFormatted)
                    .append(line.line());

            if (i < lines.size() - 1) {
                sBuilder.append(lineSeparator());
            }
        }

        return "" + sBuilder + COLOR_DEFAULT;
    }
}
