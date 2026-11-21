package cz.mipit.sscc.args;

import cz.mipit.sscc.util.color.ConsoleColor;
import cz.mipit.sscc.util.color.ConsoleColorFactory;
import cz.mipit.sscc.util.color.UnixTerminalColor;

interface Colors {
    ConsoleColor NAME = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.YELLOW
    );
    ConsoleColor OPTION = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.CYAN
    );
    ConsoleColor ARGUMENT = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.RED
    );

    ConsoleColor FORE_GREEN = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.GREEN
    );
    ConsoleColor FORE_GRAY = new UnixTerminalColor("\033[90m");
}
