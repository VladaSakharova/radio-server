package radio.config;

import java.io.IOException;
import java.util.Date;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

public final class LoggerConfig {

    private static final Formatter FORMATTER = new Formatter() {
        @Override
        public String format(LogRecord record) {
            return String.format("[%1$tH:%1$tM:%1$tS] [%2$s] %3$s%n",
                    new Date(record.getMillis()), record.getLevel(), formatMessage(record));
        }
    };

    private LoggerConfig() {
    }

    public static void configure() {
        Logger root = Logger.getLogger("");
        for (Handler handler : root.getHandlers()) {
            root.removeHandler(handler);
        }

        ConsoleHandler console = new ConsoleHandler();
        console.setFormatter(FORMATTER);
        console.setLevel(Level.ALL);
        root.addHandler(console);

        try {
            FileHandler file = new FileHandler("radio-server.log", true);
            file.setFormatter(FORMATTER);
            file.setEncoding("UTF-8");
            root.addHandler(file);
        } catch (IOException e) {
            root.warning("Не вдалося створити файл журналу: " + e.getMessage());
        }

        root.setLevel(Level.INFO);
    }
}