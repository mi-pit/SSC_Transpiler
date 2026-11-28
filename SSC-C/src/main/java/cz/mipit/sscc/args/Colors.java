package cz.mipit.sscc.args;

import cz.mipit.sscc.util.color.ConsoleColor;
import cz.mipit.sscc.util.color.UnixTerminalColor;

import static cz.mipit.sscc.util.color.ConsoleColorFactory.Color;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.Ground;
import static cz.mipit.sscc.util.color.ConsoleColorFactory.create;

public interface Colors {
    ConsoleColor FORE_GREEN = create(Ground.FORE, Color.GREEN);
    ConsoleColor FORE_YELLOW = create(Ground.FORE, Color.YELLOW);
    ConsoleColor FORE_RED = create(Ground.FORE, Color.RED);
    ConsoleColor FORE_CYAN = create(Ground.FORE, Color.CYAN);
    ConsoleColor FORE_BLUE = create(Ground.FORE, Color.BLUE);
    ConsoleColor FORE_GRAY = new UnixTerminalColor("\033[90m");

    ConsoleColor NAME = create(Ground.FORE, Color.YELLOW);
    ConsoleColor OPTION = create(Ground.FORE, Color.CYAN);
    ConsoleColor ARGUMENT = create(Ground.FORE, Color.RED);

    ConsoleColor FILENAME_COLOR = create(Ground.FORE, Color.WHITE);
    ConsoleColor COLOR_CODE = create(Ground.FORE, Color.WHITE);

    ConsoleColor COLOR_CODE_BOLD = new UnixTerminalColor("\u001B[1m" + Colors.COLOR_CODE);
    ConsoleColor COLOR_WARN = create(Ground.FORE, Color.YELLOW);
    ConsoleColor COLOR_ERROR = create(Ground.FORE, Color.RED);
    ConsoleColor DEBUG_COLOR = create(Ground.FORE, Color.MAGENTA);
    ConsoleColor VERBOSE_COLOR = create(Ground.FORE, Color.YELLOW);
}
