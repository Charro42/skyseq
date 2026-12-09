package dev.skyseq;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Fills in {variables} inside step text.
 *
 *   {n}          current cycle value / repeat number (as before)
 *   {pestplot}   plot of the most recent pest spawn
 *   {pestplot2}  the different plot before that
 *   {pestcount}  how many pests the last spawn message announced
 *   {pestmost}   plot with the most pests counted
 *   {pesttotal}  pests counted in total
 *   {plot}       plot of the crop named by {n} (cycle values like "carrot,wheat")
 *   {crop}       that crop's name
 *   {plot:wheat} plot of a named crop
 */
public final class Vars {

    /** Thrown when a variable has nothing to fill in yet; the macro stops and shows the message. */
    public static final class Missing extends RuntimeException {
        public Missing(String message) {
            super(message);
        }
    }

    private static final Pattern NAMED_PLOT = Pattern.compile("\\{plot:([^}]+)\\}", Pattern.CASE_INSENSITIVE);

    private Vars() {
    }

    public static String resolve(String text, String n, List<Crop> crops) {
        if (text == null) {
            return "";
        }
        String out = text.replace("{n}", n);
        if (out.indexOf('{') < 0) {
            return out;
        }

        out = NAMED_PLOT.matcher(out).replaceAll(r -> String.valueOf(plotOf(crops, r.group(1)).plot));

        out = sub(out, "pestplot", PestTracker.lastPlot(), "no pest seen yet");
        out = sub(out, "pestplot2", PestTracker.previousPlot(), "no second pest plot yet");
        out = sub(out, "pestcount", PestTracker.lastCount(), "no pest seen yet");
        out = sub(out, "pestmost", PestTracker.mostPlot(), "no pest seen yet");
        out = sub(out, "pesttotal", PestTracker.total(), "");

        if (out.contains("{plot}") || out.contains("{crop}")) {
            Crop c = plotOf(crops, n);
            out = out.replace("{plot}", String.valueOf(c.plot)).replace("{crop}", c.name);
        }
        return out;
    }

    private static String sub(String s, String token, int value, String whyMissing) {
        String key = "{" + token + "}";
        if (!s.contains(key)) {
            return s;
        }
        if (value < 0) {
            throw new Missing(whyMissing);
        }
        return s.replace(key, String.valueOf(value));
    }

    private static Crop plotOf(List<Crop> crops, String name) {
        String want = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (crops != null) {
            for (Crop c : crops) {
                if (c.name != null && c.name.trim().toLowerCase(Locale.ROOT).equals(want)) {
                    if (c.plot < 0) {
                        throw new Missing("no plot number set for \"" + c.name.trim() + "\"");
                    }
                    return c;
                }
            }
        }
        throw new Missing("no crop called \"" + (name == null ? "" : name.trim()) + "\" in the Garden table");
    }
}
