package dev.skyseq;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import com.mojang.blaze3d.platform.InputConstants;

/** Loads and saves everything to config/skyseq.json. */
public final class Config {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("skyseq.json");

    /** Master switch. */
    public static boolean enabled = true;
    /** Strict mode: every keybind only runs its first action per keypress. */
    public static boolean strictMode = false;
    /** Show short status messages above the hotbar. */
    public static boolean showStatus = true;
    /** How long a "Wait open/close" step waits before giving up. */
    public static int waitTimeoutMs = 4000;
    public static List<Macro> macros = new ArrayList<>();
    /** Garden table: crop name -> plot number. Used by {plot} / {crop} / {plot:name}. */
    public static List<Crop> crops = defaultCrops();

    /** The crop "Go to crop plot" uses. Index into crops; changed by the "Next crop" step or the Garden screen. */
    public static int currentCrop = 0;
    /** What "Go to pest plot" / "Go to crop plot" type. {plot} is replaced by the plot number. */
    public static String tpCommand = "/dp2 plot {plot}";

    public static String teleportCommand() {
        return tpCommand == null || tpCommand.isBlank() ? "/dp2 plot {plot}" : tpCommand;
    }

    /** Name of the current crop, or "" when the table is empty. */
    public static String currentCropName() {
        if (crops == null || crops.isEmpty()) {
            return "";
        }
        Crop c = crops.get(Math.floorMod(currentCrop, crops.size()));
        return c.name == null ? "" : c.name;
    }

    private static final class Data {
        int currentCrop = 0;
        String tpCommand = null;
        boolean enabled = true;
        boolean strictMode = false;
        boolean showStatus = true;
        int waitTimeoutMs = 4000;
        List<Macro> macros = new ArrayList<>();
        // null when the file was written by an older version, which keeps old configs loading unchanged.
        List<Crop> crops = null;
    }

    private static List<Crop> defaultCrops() {
        List<Crop> list = new ArrayList<>();
        list.add(new Crop("carrot", 7));
        list.add(new Crop("wheat", 23));
        return list;
    }

    private Config() {
    }

    public static void load() {
        if (!Files.exists(FILE)) {
            macros = defaults();
            save();
            return;
        }
        try {
            Data d = GSON.fromJson(Files.readString(FILE), Data.class);
            if (d == null) {
                throw new IllegalStateException("empty config");
            }
            enabled = d.enabled;
            strictMode = d.strictMode;
            showStatus = d.showStatus;
            waitTimeoutMs = d.waitTimeoutMs <= 0 ? 4000 : d.waitTimeoutMs;
            macros = d.macros != null ? d.macros : new ArrayList<>();
            if (d.tpCommand == null) {
                // First launch after the keybind update: add the ready-made Garden keybinds once (no key set yet).
                macros.addAll(gardenMacros());
            }
            crops = d.crops != null ? d.crops : defaultCrops();
            currentCrop = d.currentCrop;
            tpCommand = d.tpCommand != null ? d.tpCommand : "/dp2 plot {plot}";
            crops.removeIf(c -> c == null);
            for (Crop c : crops) {
                if (c.name == null) {
                    c.name = "";
                }
            }
            for (Macro m : macros) {
                if (m.steps == null) {
                    m.steps = new ArrayList<>();
                }
                if (m.mode == null) {
                    m.mode = Macro.Mode.ONCE;
                }
                if (m.mode == Macro.Mode.HOLD && (m.holdSeconds == 60 || m.holdSeconds == 150)) {
                    m.holdSeconds = 300; // old defaults; the new default is 5 minutes
                }
                for (Step s : m.steps) {
                    if (s.type == null) {
                        s.type = Step.Type.WAIT;
                    }
                    if (s.text == null) {
                        s.text = "";
                    }
                }
            }
        } catch (Exception e) {
            // Keep the broken file around so nothing is lost, then start fresh.
            try {
                Files.move(FILE, FILE.resolveSibling("skyseq.json.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // nothing more we can do
            }
            macros = defaults();
            save();
        }
    }

    public static synchronized void save() {
        Data d = new Data();
        d.enabled = enabled;
        d.strictMode = strictMode;
        d.showStatus = showStatus;
        d.waitTimeoutMs = waitTimeoutMs;
        d.macros = macros;
        d.crops = crops;
        d.currentCrop = currentCrop;
        d.tpCommand = tpCommand;
        try {
            Files.createDirectories(FILE.getParent());
            Path tmp = FILE.resolveSibling("skyseq.json.tmp");
            Files.writeString(tmp, GSON.toJson(d));
            try {
                Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            System.err.println("[SkySeq] Could not save config: " + e);
        }
    }

    /** The loadout-cycling example from the spec, bound to Mouse 5 but switched off until you enable it. */
    private static List<Macro> defaults() {
        Macro m = new Macro();
        m.name = "Loadout cycle";
        m.enabled = false;
        m.mouse = true;
        m.code = InputConstants.MOUSE_BUTTON_5;
        m.mode = Macro.Mode.CYCLE;
        m.cycleValues = "1,2,3";
        m.steps.add(new Step(Step.Type.COMMAND, "/loadout", 100));
        m.steps.add(new Step(Step.Type.WAIT_OPEN, "", 150));
        m.steps.add(new Step(Step.Type.KEY, "{n}", 150));
        m.steps.add(new Step(Step.Type.ESCAPE, "", 0));
        List<Macro> list = new ArrayList<>();
        list.add(m);
        list.addAll(gardenMacros());
        return list;
    }

    /** Ready-made Garden keybinds. They have no key yet: open one and click Trigger to pick it. */
    private static List<Macro> gardenMacros() {
        List<Macro> list = new ArrayList<>();
        list.add(gardenMacro("Garden: go to pest plot", Step.Type.GO_PEST));
        list.add(gardenMacro("Garden: go to crop plot", Step.Type.GO_CROP));
        list.add(gardenMacro("Garden: next crop", Step.Type.NEXT_CROP));
        return list;
    }

    private static Macro gardenMacro(String name, Step.Type type) {
        Macro m = new Macro();
        m.name = name;
        m.steps.add(new Step(type, "", 150));
        return m;
    }
}
