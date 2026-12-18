package app.flowcue.app;

import app.flowcue.security.Redaction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Local rotating log (3 x 1 MB). Every line passes through token redaction. Nothing is uploaded. */
public final class LoggingSetup {
    private LoggingSetup() {
    }

    public static void init(Path logDir) {
        Logger root = Logger.getLogger("");
        for (Handler h : root.getHandlers()) {
            root.removeHandler(h);
        }
        Formatter fmt = new Formatter() {
            @Override
            public String format(LogRecord r) {
                String msg = formatMessage(r);
                String line = Instant.ofEpochMilli(r.getMillis()) + " " + r.getLevel() + " "
                        + r.getLoggerName().replaceAll("^.*\\.", "") + ": " + msg;
                if (r.getThrown() != null) {
                    line += " [" + r.getThrown().getClass().getSimpleName() + ": " + r.getThrown().getMessage() + "]";
                }
                return Redaction.redact(line) + System.lineSeparator();
            }
        };
        try {
            Files.createDirectories(logDir);
            FileHandler fh = new FileHandler(logDir.resolve("flowcue-%g.log").toString(), 1_000_000, 3, true);
            fh.setFormatter(fmt);
            fh.setLevel(Level.INFO);
            root.addHandler(fh);
        } catch (IOException e) {
            // fall back to console only
        }
        ConsoleHandler ch = new ConsoleHandler();
        ch.setFormatter(fmt);
        ch.setLevel(Level.WARNING);
        root.addHandler(ch);
        root.setLevel(Level.INFO);
    }
}
