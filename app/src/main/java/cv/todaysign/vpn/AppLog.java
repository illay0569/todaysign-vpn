package cv.todaysign.vpn;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** In-memory ring buffer of recent app/core log lines for the log viewer. */
public class AppLog {
    private static final int MAX = 400;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm:ss", Locale.US);

    public static synchronized void add(String msg) {
        if (msg == null) return;
        for (String line : msg.split("\n")) {
            if (line.trim().isEmpty()) continue;
            LINES.addLast(FMT.format(new Date()) + "  " + line.trim());
            while (LINES.size() > MAX) LINES.removeFirst();
        }
    }

    public static synchronized String dump() {
        if (LINES.isEmpty()) return "(no logs yet)";
        StringBuilder b = new StringBuilder();
        for (String l : LINES) b.append(l).append("\n");
        return b.toString();
    }

    public static synchronized void clear() { LINES.clear(); }
}
