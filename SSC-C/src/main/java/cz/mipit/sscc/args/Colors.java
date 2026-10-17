package cz.mipit.sscc.args;

import cz.mipit.sscc.util.color.ConsoleColor;
import cz.mipit.sscc.util.color.ConsoleColorFactory;
import cz.mipit.sscc.util.color.UnixTerminalColor;

final class Colors {
    static final ConsoleColor NAME = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.YELLOW
    );
    static final ConsoleColor OPTION = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.CYAN
    );
    static final ConsoleColor ARGUMENT = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.RED
    );

    static final ConsoleColor GREEN = ConsoleColorFactory.create(
            ConsoleColorFactory.Ground.FORE,
            ConsoleColorFactory.Color.GREEN
    );
    static final ConsoleColor GRAY = new UnixTerminalColor("\033[90m");
}
