package cz.mipit.sscc.args;

import cz.mipit.sscc.util.color.ConsoleColor;
import cz.mipit.sscc.util.color.UnixTerminalColor;

import static cz.mipit.sscc.util.color.ConsoleColorFactory.Color;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.Ground;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.create;

public interface Colors {
    ConsoleColor NAME = create(
            Ground.FORE,
            Color.YELLOW
    );
    ConsoleColor OPTION = create(
            Ground.FORE,
            Color.CYAN
    );
    ConsoleColor ARGUMENT = create(
            Ground.FORE,
            Color.RED
    );

    ConsoleColor FORE_GREEN = create(
            Ground.FORE,
            Color.GREEN
    );
    ConsoleColor FORE_GRAY = new UnixTerminalColor("\033[90m");

    ConsoleColor FILENAME_COLOR = create(Ground.FORE, Color.WHITE);
    ConsoleColor COLOR_CODE = create(Ground.FORE, Color.WHITE);


    ConsoleColor COLOR_CODE_BOLD = new UnixTerminalColor("\u001B[1m" + Colors.COLOR_CODE);
    ConsoleColor COLOR_WARN = create(Ground.FORE, Color.YELLOW);
    ConsoleColor COLOR_ERROR = create(Ground.FORE, Color.RED);
    ConsoleColor DEBUG_COLOR = create(Ground.FORE, Color.MAGENTA);
    ConsoleColor VERBOSE_COLOR = create(Ground.FORE, Color.YELLOW);
}
