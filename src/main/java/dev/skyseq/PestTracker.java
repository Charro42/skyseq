package dev.skyseq;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Remembers the plots where pests spawned and have not been visited yet, read from chat:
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

    /** Plots with a spawn you have not teleported to yet, oldest first. Going there removes it. */
    private static final List<Integer> pending = new ArrayList<>();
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
            int p = Integer.parseInt(m.group("plot"));
            pending.remove(Integer.valueOf(p)); // a repeat spawn there moves it to the front of the queue
            pending.add(p);
            while (pending.size() > 8) {
                pending.remove(0);
            }
            return Result.READ;
        }
        // Mentions pests but we could not get a plot out of it: report each distinct line once.
        if (t.toLowerCase(Locale.ROOT).contains("pest") && !t.startsWith("[SkySeq]") && !t.equals(lastUnreadable)) {
            lastUnreadable = t;
            return Result.UNREADABLE;
        }
        return Result.IGNORED;
    }

    /** Newest plot with a spawn not yet visited, or -1 if there is none (nothing to teleport to). */
    public static synchronized int plot() {
        return pending.isEmpty() ? -1 : pending.get(pending.size() - 1);
    }

    /** Same as plot(), but marks it as handled: a second press will not go there again. */
    public static synchronized int take() {
        return pending.isEmpty() ? -1 : pending.remove(pending.size() - 1);
    }

    /** How many plots are still waiting. */
    public static synchronized int waiting() {
        return pending.size();
    }

    public static synchronized void reset() {
        pending.clear();
    }
}
