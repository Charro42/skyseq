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

    // Anchored at the start so a player typing the same words in chat ("Name: ...") is ignored.
    // The first word ("YUCK!", and whatever other exclamations Hypixel uses) is optional and not checked.
    private static final Pattern SPAWN = Pattern.compile(
            "^\\s*(?:[A-Za-z]+!\\s*)?(?:(\\d+)|an?)\\s+Pests?\\s+(?:have|has)\\s+(?:spawned|appeared)"
                    + "\\s+in\\s+(?:the\\s+)?Plot\\s*-?\\s*(\\d+)",
            Pattern.CASE_INSENSITIVE);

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
        Matcher m = SPAWN.matcher(plainText);
        if (!m.find()) {
            return false;
        }
        int count = m.group(1) != null ? Integer.parseInt(m.group(1)) : 1;
        int plot = Integer.parseInt(m.group(2));
        if (plot != last) {
            previous = last;
            last = plot;
        }
        lastCount = count;
        tally.merge(plot, count, Integer::sum);
        return true;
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
