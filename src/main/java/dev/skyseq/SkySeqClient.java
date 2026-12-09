package dev.skyseq;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class SkySeqClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        Config.load();
        ClientTickEvents.END_CLIENT_TICK.register(Engine::tick);

        // Pest plot for the {pestplot} variable, read from chat (and the action bar).
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = message.getString();
            PestTracker.Result r = PestTracker.onMessage(text);
            if (r == PestTracker.Result.READ) {
                show("Pests: plot " + PestTracker.plot());
            } else if (r == PestTracker.Result.UNREADABLE) {
                String shown = text.trim();
                show("Saw a pest line I couldn't read: " + (shown.length() > 90 ? shown.substring(0, 90) + "..." : shown));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PestTracker.reset());
    }

    private static void show(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (Config.showStatus && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("[SkySeq] " + message));
        }
    }
}
