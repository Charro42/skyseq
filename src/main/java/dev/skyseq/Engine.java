package dev.skyseq;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import dev.skyseq.mixin.KeyboardHandlerAccessor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * Watches for keybind presses and runs their sequences, one step per client tick (50 ms).
 *
 * Safeguards: only one sequence runs at a time, new triggers are ignored while one is running
 * or cooling down, triggers are ignored while any screen is open, and every wait has a timeout.
 */
public final class Engine {

    private enum Wait { NONE, OPEN, CLOSE }

    private static Runner active;
    private static Hold hold;
    private static final List<InputConstants.Key> pendingRelease = new ArrayList<>();
    private static final List<KeyEvent> pendingKeyReleases = new ArrayList<>();

    private Engine() {
    }

    public static void tick(Minecraft mc) {
        if (!pendingRelease.isEmpty()) {
            for (InputConstants.Key k : pendingRelease) {
                KeyMapping.set(k, false);
            }
            pendingRelease.clear();
        }
        if (!pendingKeyReleases.isEmpty()) {
            if (mc.getWindow() != null) {
                KeyboardHandlerAccessor keyboard = (KeyboardHandlerAccessor) mc.keyboardHandler;
                for (KeyEvent event : pendingKeyReleases) {
                    keyboard.skyseq$keyPress(mc.getWindow().handle(), InputConstants.RELEASE, event);
                }
            }
            pendingKeyReleases.clear();
        }
        // The bind button in the config screen also works from the title screen.
        if (Capture.active()) {
            Capture.poll();
            return;
        }
        if (mc.player == null) {
            active = null;
            return;
        }

        if (active != null) {
            active.tick(mc);
        }

        boolean holdEnded = false;
        if (hold != null) {
            String why = hold.tick(mc);
            if (why != null) {
                hold.release();
                status(mc, hold.macro.name + ": released (" + why + ")");
                hold = null;
                holdEnded = true;
            }
        }

        boolean allow = Config.enabled && mc.gui.screen() == null && active == null;
        long now = System.nanoTime();
        Macro pick = null;
        Macro skippedPest = null;
        for (Macro m : Config.macros) {
            boolean down = m.enabled && m.code >= 0 && isDown(m);
            boolean pressed = down && !m.wasDown;
            m.wasDown = down;
            boolean isHold = m.mode == Macro.Mode.HOLD;
            if (!pressed || !allow || now < m.cooldownUntil || (!isHold && m.steps.isEmpty())) {
                continue;
            }
            if (isHold && holdEnded) {
                continue; // this press just switched an active hold off
            }
            boolean restricted = m.areas != null && !m.areas.isBlank();
            if (restricted && !Area.matches(m.areas)) {
                continue;
            }
            // A keybind that needs {pestplot} steps aside while no pest has been seen, so another keybind
            // on the same button (e.g. your loadout cycle) still runs instead of being blocked by it.
            if (needsPest(m) && PestTracker.plot() < 0) {
                skippedPest = m;
                continue;
            }
            // Area-restricted keybinds beat unrestricted ones on the same button; otherwise the one higher in the list wins.
            if (pick == null || (restricted && (pick.areas == null || pick.areas.isBlank()))) {
                pick = m;
            }
        }
        if (pick != null) {
            launch(mc, pick, 0);
        } else if (skippedPest != null) {
            status(mc, skippedPest.name + ": no new pest to go to");
        }
    }

    private static boolean needsPest(Macro m) {
        if (m.steps != null) {
            for (Step st : m.steps) {
                if (st.text != null && st.text.contains("{pestplot}")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Starts a keybind: a hold toggles on, anything else runs its steps. depth counts chained "Run keybind" calls. */
    private static void launch(Minecraft mc, Macro m, int depth) {
        if (m.mode == Macro.Mode.HOLD) {
            startHold(mc, m);
        } else {
            active = new Runner(m, depth);
        }
    }

    private static Macro findMacro(String name, Macro except) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (Macro m : Config.macros) {
            if (m != except && m.name != null && m.name.trim().equalsIgnoreCase(name.trim())) {
                return m;
            }
        }
        return null;
    }

    private static void startHold(Minecraft mc, Macro m) {
        int[] target = Keys.parseHold(m.holdTarget);
        if (target == null) {
            status(mc, m.name + ": set what to hold first");
            return;
        }
        if (hold != null) {
            hold.release();
        }
        hold = new Hold(m, target[0] == 1, target[1]);
        hold.begin();
        status(mc, m.name + ": holding " + m.holdTarget.trim());
    }

    /**
     * Toggle hold: keeps a key or mouse button held down until you do anything else.
     * Stops on any new key press that is not in the allowed list, any new mouse click, a menu opening,
     * leaving the world, or the time limit.
     */
    private static final class Hold {
        final Macro macro;
        final boolean mouse;
        final int code;
        final InputConstants.Key key;
        final Set<Integer> allowed = new HashSet<>();
        final long until;
        Set<Integer> prevKeys = new HashSet<>();
        Set<Integer> prevMouse;

        Hold(Macro macro, boolean mouse, int code) {
            this.macro = macro;
            this.mouse = mouse;
            this.code = code;
            this.key = mouse ? InputConstants.Type.MOUSE.getOrCreate(code) : InputConstants.Type.KEYSYM.getOrCreate(code);
            if (macro.holdAllow != null) {
                for (String token : macro.holdAllow.split(",")) {
                    int k = Keys.parseKey(token);
                    if (k >= 0) {
                        allowed.add(k);
                    }
                }
            }
            if (!mouse) {
                allowed.add(code);
            }
            this.until = System.nanoTime() + Math.max(1, Math.min(600, macro.holdSeconds)) * 1_000_000_000L;
        }

        void begin() {
            // Keys/buttons already down when the hold starts (like the trigger itself) must not count as new presses.
            for (int k : Keys.allKeys()) {
                if (Keys.isDown(k)) {
                    prevKeys.add(k);
                }
            }
            prevMouse = MouseState.snapshot();
            KeyMapping.set(key, true);
            if (mouse) {
                KeyMapping.click(key);
            }
        }

        /** Returns why the hold should stop, or null to keep holding. */
        String tick(Minecraft mc) {
            if (mc.player == null) {
                return "left the world";
            }
            if (mc.gui.screen() != null) {
                return "menu opened";
            }
            if (macro.areas != null && !macro.areas.isBlank() && !Area.matches(macro.areas)) {
                return "left the area";
            }
            if (System.nanoTime() > until) {
                return "time limit";
            }
            Set<Integer> nowKeys = new HashSet<>();
            String reason = null;
            for (int k : Keys.allKeys()) {
                if (Keys.isDown(k)) {
                    nowKeys.add(k);
                    if (!prevKeys.contains(k) && !allowed.contains(k)) {
                        reason = "you pressed " + Keys.keyName(k);
                    }
                }
            }
            prevKeys = nowKeys;
            Set<Integer> nowMouse = MouseState.snapshot();
            for (int b : nowMouse) {
                if (!prevMouse.contains(b)) {
                    reason = "mouse click";
                }
            }
            prevMouse = nowMouse;
            if (reason != null) {
                return reason;
            }
            // The game resets key states when menus close and when physical keys are released, so keep re-applying.
            KeyMapping.set(key, true);
            return null;
        }

        void release() {
            KeyMapping.set(key, false);
            KeyMapping.setAll();
        }
    }

    private static boolean isDown(Macro m) {
        if (m.mouse) {
            return MouseState.isDown(m.code);
        }
        return Keys.isDown(m.code);
    }

    private static long ms(int value) {
        return Math.max(0, Math.min(60_000, value)) * 1_000_000L;
    }

    private static final class Runner {
        final Macro macro;
        final List<Step> steps;
        int totalIterations = 1;
        int iteration = 0;
        int index = 0;
        String value = "";
        long notBefore = 0;
        Wait wait = Wait.NONE;
        Step waitStep;
        long deadline;

        final int depth;
        Macro pendingCall;

        Runner(Macro m, int depth) {
            this.depth = depth;
            this.macro = m;
            this.steps = new ArrayList<>(m.steps);
            switch (m.mode) {
                case CYCLE -> {
                    List<String> values = m.values();
                    value = values.isEmpty() ? "" : values.get(Math.floorMod(m.cycleIndex, values.size()));
                }
                case REPEAT -> {
                    totalIterations = Math.max(1, Math.min(50, m.repeatCount));
                    value = "1";
                }
                default -> {
                }
            }
            if (Config.strictMode) {
                // Strict mode: one action per keypress (the first real action that applies to this value).
                List<Step> first = new ArrayList<>();
                for (Step s : steps) {
                    boolean waitOnly = s.type == Step.Type.WAIT || s.type == Step.Type.WAIT_OPEN || s.type == Step.Type.WAIT_CLOSE
                            || s.type == Step.Type.RUN; // chaining would defeat "one action per press"
                    if (!waitOnly && applies(s)) {
                        first.add(s);
                        break;
                    }
                }
                steps.clear();
                steps.addAll(first);
            }
        }

        /** "When n" tags only matter in Cycle and Repeat mode. */
        private boolean applies(Step s) {
            return macro.mode == Macro.Mode.ONCE || s.appliesTo(value);
        }

        void tick(Minecraft mc) {
            if (mc.player == null) {
                active = null;
                return;
            }
            long now = System.nanoTime();
            if (now < notBefore) {
                return;
            }

            if (wait == Wait.OPEN) {
                if (screenMatches(mc, waitStep.text)) {
                    wait = Wait.NONE;
                    notBefore = now + ms(waitStep.delayMs);
                } else if (now > deadline) {
                    abort(mc, "menu did not open");
                }
                return;
            }
            if (wait == Wait.CLOSE) {
                if (mc.gui.screen() == null) {
                    wait = Wait.NONE;
                    notBefore = now + ms(waitStep.delayMs);
                } else if (now > deadline) {
                    abort(mc, "menu did not close");
                }
                return;
            }

            while (index < steps.size() && !applies(steps.get(index))) {
                index++;
            }
            if (index >= steps.size()) {
                nextIterationOrFinish(mc, now);
                return;
            }

            Step s = steps.get(index++);
            try {
            switch (s.type) {
                case COMMAND -> sendText(mc, resolve(s.text));
                case KEY -> pressKey(mc, Keys.parseKey(resolve(s.text)));
                case CLICK -> click(mc, Keys.parseMouse(resolve(s.text)));
                case ESCAPE -> {
                    if (mc.gui.screen() != null) {
                        mc.gui.screen().onClose();
                    }
                }
                case WAIT -> {
                }
                case RUN -> {
                    String target = resolve(s.text).trim();
                    Macro t = findMacro(target, macro);
                    if (t == null) {
                        status(mc, macro.name + ": no other keybind called \"" + target + "\"");
                    } else if (depth >= 4) {
                        status(mc, macro.name + ": too many keybinds chained");
                    } else {
                        pendingCall = t;
                    }
                }
                case WAIT_OPEN -> {
                    wait = Wait.OPEN;
                    waitStep = s;
                    deadline = now + ms(Config.waitTimeoutMs);
                    return;
                }
                case WAIT_CLOSE -> {
                    wait = Wait.CLOSE;
                    waitStep = s;
                    deadline = now + ms(Config.waitTimeoutMs);
                    return;
                }
            }
            } catch (PestTracker.NoPest e) {
                abort(mc, e.getMessage());
                return;
            }
            notBefore = now + ms(s.delayMs);
        }

        private void nextIterationOrFinish(Minecraft mc, long now) {
            iteration++;
            if (iteration < totalIterations) {
                index = 0;
                value = String.valueOf(iteration + 1);
                notBefore = now + ms(100);
                return;
            }
            if (macro.mode == Macro.Mode.CYCLE) {
                int size = macro.values().size();
                if (size > 0) {
                    status(mc, macro.name + ": " + value);
                    macro.cycleIndex = (macro.cycleIndex + 1) % size;
                    Config.save();
                }
            }
            macro.cooldownUntil = now + ms(macro.cooldownMs);
            active = null;
            Macro next = pendingCall;
            if (next != null && next.enabled && (next.areas == null || next.areas.isBlank() || Area.matches(next.areas))) {
                launch(mc, next, depth + 1);
            }
        }

        private void abort(Minecraft mc, String why) {
            status(mc, macro.name + " stopped: " + why);
            macro.cooldownUntil = System.nanoTime() + ms(macro.cooldownMs);
            active = null;
        }

        private String resolve(String text) {
            if (text == null) {
                return "";
            }
            String out = text.replace("{n}", value);
            if (out.contains("{pestplot}")) {
                int p = PestTracker.take(); // going there counts it as handled
                if (p < 0) {
                    throw new PestTracker.NoPest("no new pest to go to");
                }
                out = out.replace("{pestplot}", String.valueOf(p));
            }
            return out;
        }
    }

    private static boolean screenMatches(Minecraft mc, String filter) {
        if (mc.gui.screen() == null) {
            return false;
        }
        if (filter == null || filter.isBlank()) {
            return true;
        }
        String title = mc.gui.screen().getTitle().getString().toLowerCase(Locale.ROOT);
        return title.contains(filter.trim().toLowerCase(Locale.ROOT));
    }

    private static void sendText(Minecraft mc, String text) {
        String t = text.trim();
        if (t.isEmpty()) {
            return;
        }
        if (t.startsWith("/")) {
            mc.player.connection.sendCommand(t.substring(1));
        } else {
            mc.player.connection.sendChat(t);
        }
    }

    private static void pressKey(Minecraft mc, int code) {
        if (code < 0 || mc.getWindow() == null) {
            return;
        }
        // Goes through the game's own keyboard handler: works the same in menus and in the world,
        // and is seen by vanilla key mappings and other mods. The release is sent on the next tick.
        KeyEvent event = new KeyEvent(code, 0, 0);
        KeyboardHandlerAccessor keyboard = (KeyboardHandlerAccessor) mc.keyboardHandler;
        keyboard.skyseq$keyPress(mc.getWindow().handle(), InputConstants.PRESS, event);
        pendingKeyReleases.add(event);
    }

    private static void click(Minecraft mc, int button) {
        if (button < 0) {
            return;
        }
        if (mc.gui.screen() != null) {
            double x = mc.mouseHandler.getScaledXPos(mc.getWindow());
            double y = mc.mouseHandler.getScaledYPos(mc.getWindow());
            MouseButtonEvent event = new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
            mc.gui.screen().mouseClicked(event, false);
            mc.gui.screen().mouseReleased(event);
        } else {
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(button);
            KeyMapping.set(key, true);
            KeyMapping.click(key);
            pendingRelease.add(key);
        }
    }

    private static void status(Minecraft mc, String message) {
        if (Config.showStatus && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("[SkySeq] " + message));
        }
    }
}
