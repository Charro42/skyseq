package dev.skyseq;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Remembers where Garden pests spawned, read from the chat line, e.g.
 * "YUCK! 6  Pest have spawned in Plot - 7!".
 * No Minecraft classes in here on purpose, so the parsing can be tested on its own.
 */
public final class PestTracker {

    // Loose on purpose: any line with "Pest(s)", then "spawn.../appear...", then "Plot - N". The number just before "Pest" is the count
    // (1 if there is none). Player chat ("Name: ...") is ignored by checking for a ':' before the word Pest.
    private static final Pattern SPAWN = Pattern.compile(
            "^(?<before>[^\\n]*?)\\bPests?\\b.*?\\b(?:spawn\\w*|appear\\w*)\\b.*?\\bPlot\\s*-?\\s*(?<plot>\\d+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT = Pattern.compile("(\\d+)\\s*$");

    /** For the debug readout on the Garden screen. */
    private static int linesRead = 0;
    private static String lastPestLine = "";
    private static boolean lastPestLineMatched = false;

    private static int last = -1;
    private static int lastCount = -1;
    private static int previous = -1;
    /** plot -> pests counted there since the last reset (spawns only; clearing a pest is not announced in a way we read). */
    private static final Map<Integer, Integer> tally = new LinkedHashMap<>();

    private PestTracker() {
    }

    /** Feed every incoming chat line here. Returns true if it was a pest spawn message. */
    public static synchronized boolean onMessage(String plainText) {
        if (plainText == null) {
            return false;
        }
        linesRead++;
        boolean mentionsPest = plainText.toLowerCase(java.util.Locale.ROOT).contains("pest");
        Matcher m = SPAWN.matcher(plainText.trim());
        boolean ok = m.find() && m.group("before").indexOf(':') < 0;
        if (mentionsPest) {
            lastPestLine = plainText.trim();
            lastPestLineMatched = ok;
        }
        if (!ok) {
            return false;
        }
        Matcher c = COUNT.matcher(m.group("before").trim());
        int count = c.find() ? Integer.parseInt(c.group(1)) : 1;
        int plot = Integer.parseInt(m.group("plot"));
        if (plot != last) {
            previous = last;
            last = plot;
        }
        lastCount = count;
        tally.merge(plot, count, Integer::sum);
        return true;
    }

    public static synchronized int linesRead() {
        return linesRead;
    }

    /** The newest chat line that contained the word "pest", and whether we understood it. */
    public static synchronized String lastPestLine() {
        return lastPestLine.isEmpty() ? "(none yet)" : (lastPestLineMatched ? "[read OK] " : "[NOT understood] ") + lastPestLine;
    }

    public static synchronized void reset() {
        last = -1;
        lastCount = -1;
        previous = -1;
        tally.clear();
    }

    /** Plot of the most recent spawn, or -1. */
    public static synchronized int lastPlot() {
        return last;
    }

    /** The plot before that (a different one), or -1. */
    public static synchronized int previousPlot() {
        return previous;
    }

    /** How many pests the most recent message announced, or -1. */
    public static synchronized int lastCount() {
        return lastCount;
    }

    /** Plot with the most pests counted, or -1. Ties go to the one counted first. */
    public static synchronized int mostPlot() {
        int best = -1;
        int bestCount = 0;
        for (Map.Entry<Integer, Integer> e : tally.entrySet()) {
            if (e.getValue() > bestCount) {
                best = e.getKey();
                bestCount = e.getValue();
            }
        }
        return best;
    }

    public static synchronized int total() {
        int sum = 0;
        for (int v : tally.values()) {
            sum += v;
        }
        return sum;
    }

    public static synchronized String describe() {
        if (last < 0) {
            return "No pests seen yet";
        }
        StringBuilder sb = new StringBuilder("Last: plot ").append(last).append(" (").append(lastCount).append(")");
        if (previous >= 0) {
            sb.append("  |  before: plot ").append(previous);
        }
        sb.append("  |  most: plot ").append(mostPlot()).append("  |  total counted: ").append(total());
        return sb.toString();
    }
}
