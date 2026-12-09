package dev.skyseq;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Garden settings: the crop -> plot table, plus what the pest tracker has seen. */
public final class GardenScreen extends Screen {

    private final Screen parent;
    private int page = 0;

    public GardenScreen(Screen parent) {
        super(Component.literal("Garden"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cw = Math.min(320, this.width - 20);
        int left = (this.width - cw) / 2;

        this.addRenderableWidget(new StringWidget(left, 8, cw, 9, this.title, this.font));
        this.addRenderableWidget(new StringWidget(left, 20, cw, 9,
                Component.literal(PestTracker.describe()).withStyle(ChatFormatting.YELLOW), this.font));

        // Current crop (click to switch) and the teleport command, side by side.
        int halfW = (cw - 4) / 2;
        this.addRenderableWidget(new StringWidget(left, 33, halfW, 9, Component.literal("Current crop (click to switch)"), this.font));
        this.addRenderableWidget(new StringWidget(left + halfW + 4, 33, halfW, 9, Component.literal("Teleport command"), this.font));
        String cropLabel;
        if (Config.crops.isEmpty()) {
            cropLabel = "(add a crop below)";
        } else {
            Crop cur = Config.crops.get(Math.floorMod(Config.currentCrop, Config.crops.size()));
            cropLabel = (cur.name == null || cur.name.isBlank() ? "(unnamed)" : cur.name)
                    + (cur.plot >= 0 ? "  - plot " + cur.plot : "  - no plot");
        }
        Button cropButton = Button.builder(Component.literal(cropLabel).withStyle(ChatFormatting.GREEN), b -> {
            if (!Config.crops.isEmpty()) {
                Config.currentCrop = (Math.floorMod(Config.currentCrop, Config.crops.size()) + 1) % Config.crops.size();
                Config.save();
            }
            this.rebuildWidgets();
        }).bounds(left, 43, halfW, 20).build();
        cropButton.active = !Config.crops.isEmpty();
        this.addRenderableWidget(cropButton);
        EditBox tp = new EditBox(this.font, left + halfW + 4, 43, halfW, 20, Component.literal("Teleport command"));
        tp.setMaxLength(60);
        tp.setHint(Component.literal("/dp2 plot {plot}"));
        tp.setValue(Config.tpCommand == null ? "" : Config.tpCommand);
        tp.setResponder(v -> Config.tpCommand = v);
        this.addRenderableWidget(tp);

        int headY = 68;
        int plotW = 54;
        int xW = 24;
        int nameW = cw - plotW - xW - 8;
        this.addRenderableWidget(new StringWidget(left, headY, nameW, 9, Component.literal("Crop name (a cycle value)"), this.font));
        this.addRenderableWidget(new StringWidget(left + nameW + 4, headY, plotW, 9, Component.literal("Plot"), this.font));

        int rowsTop = headY + 11;
        int rowH = 23;
        int perPage = Math.max(1, (this.height - 104 - rowsTop) / rowH);
        int count = Config.crops.size();
        int pages = Math.max(1, (count + perPage - 1) / perPage);
        page = Mth.clamp(page, 0, pages - 1);

        for (int i = 0; i < perPage; i++) {
            int idx = page * perPage + i;
            if (idx >= count) {
                break;
            }
            Crop c = Config.crops.get(idx);
            int y = rowsTop + i * rowH;

            EditBox name = new EditBox(this.font, left, y, nameW, 20, Component.literal("Crop"));
            name.setMaxLength(30);
            name.setHint(Component.literal("carrot"));
            name.setValue(c.name == null ? "" : c.name);
            name.setResponder(v -> c.name = v);
            this.addRenderableWidget(name);

            EditBox plot = new EditBox(this.font, left + nameW + 4, y, plotW, 20, Component.literal("Plot"));
            plot.setMaxLength(3);
            plot.setHint(Component.literal("7"));
            plot.setValue(c.plot < 0 ? "" : String.valueOf(c.plot));
            plot.setResponder(v -> c.plot = parsePlot(v));
            this.addRenderableWidget(plot);

            this.addRenderableWidget(Button.builder(Component.literal("x").withStyle(ChatFormatting.RED), b -> {
                Config.crops.remove(idx);
                Config.save();
                this.rebuildWidgets();
            }).bounds(left + cw - xW, y, xW, 20).build());
        }

        // Short help
        String seen = PestTracker.lastPestLine();
        int maxChars = Math.max(20, cw / 6);
        if (seen.length() > maxChars) {
            seen = seen.substring(0, maxChars - 3) + "...";
        }
        this.addRenderableWidget(new StringWidget(left, this.height - 100, cw, 9,
                Component.literal("Chat lines read: " + PestTracker.linesRead()), this.font));
        this.addRenderableWidget(new StringWidget(left, this.height - 89, cw, 9,
                Component.literal("Last pest line: " + seen), this.font));

        // Pager
        int pagerY = this.height - 74;
        this.addRenderableWidget(Button.builder(Component.literal("< Prev"), b -> {
            page--;
            this.rebuildWidgets();
        }).bounds(left, pagerY, 60, 20).build()).active = page > 0;
        this.addRenderableWidget(new StringWidget(left + 60, pagerY + 6, cw - 120, 9,
                Component.literal("Page " + (page + 1) + " / " + pages + "  (" + count + " crops)"), this.font));
        this.addRenderableWidget(Button.builder(Component.literal("Next >"), b -> {
            page++;
            this.rebuildWidgets();
        }).bounds(left + cw - 60, pagerY, 60, 20).build()).active = page < pages - 1;

        // Reset pests
        this.addRenderableWidget(Button.builder(Component.literal("Reset pest memory"), b -> {
            PestTracker.reset();
            this.rebuildWidgets();
        }).bounds(left, this.height - 50, cw, 20).build());

        // Bottom row
        int bottomY = this.height - 26;
        this.addRenderableWidget(Button.builder(Component.literal("+ Add crop"), b -> {
            Config.crops.add(new Crop("", -1));
            Config.save();
            this.page = Integer.MAX_VALUE;
            this.rebuildWidgets();
        }).bounds(left, bottomY, cw / 2 - 2, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> this.onClose())
                .bounds(left + cw / 2 + 2, bottomY, cw / 2 - 2, 20).build());
    }

    private static int parsePlot(String v) {
        try {
            return Mth.clamp(Integer.parseInt(v.trim()), 0, 999);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }

    @Override
    public void removed() {
        Config.save();
    }
}
