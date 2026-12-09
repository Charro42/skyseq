package dev.skyseq;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Remembers the plot where pests last spawned, read from chat:
 * "YUCK! 6  Pest have spawned in Plot - 7!"  ->  plot 7.
 * Used through the {pestplot} variable. No Minecraft classes here so it can be tested on its own.
 */
public final class PestTracker {

    /** Thrown when a step uses {pestplot} but no pest has been seen yet. */
    public static final class NoPest extends RuntimeException {
        public NoPest(String message) {
            super(message);
        }
    }

    // "Pest(s)" ... "spawned/appeared" ... "Plot - N". Anything typed by a player ("Name: ...") is ignored.
    private static final Pattern SPAWN = Pattern.compile(
            "^(?<before>[^\\n]*?)\\bPests?\\b.*?\\b(?:spawn\\w*|appear\\w*)\\b.*?\\bPlot\\s*-?\\s*(?<plot>\\d+)",
            Pattern.CASE_INSENSITIVE);

    private static int plot = -1;
    private static String lastUnreadable = "";

    private PestTracker() {
    }

    /** What happened with a chat line. */
    public enum Result { IGNORED, READ, UNREADABLE }

    public static synchronized Result onMessage(String text) {
        if (text == null) {
            return Result.IGNORED;
        }
        String t = text.trim();
        Matcher m = SPAWN.matcher(t);
        if (m.find() && m.group("before").indexOf(':') < 0) {
            plot = Integer.parseInt(m.group("plot"));
            return Result.READ;
        }
        // Mentions pests but we could not get a plot out of it: report each distinct line once.
        if (t.toLowerCase(Locale.ROOT).contains("pest") && !t.startsWith("[SkySeq]") && !t.equals(lastUnreadable)) {
            lastUnreadable = t;
            return Result.UNREADABLE;
        }
        return Result.IGNORED;
    }

    /** Plot of the most recent pest spawn, or -1 if none seen yet. */
    public static synchronized int plot() {
        return plot;
    }

    public static synchronized void reset() {
        plot = -1;
    }
}
