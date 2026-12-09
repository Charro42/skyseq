package dev.skyseq;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class SkySeqClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        Config.load();
        ClientTickEvents.END_CLIENT_TICK.register(Engine::tick);

        // Garden pests: read "... Pest have spawned in Plot - 7!" from chat (not the action bar).
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            // Overlay (action bar) lines are read too, in case Hypixel shows the pest alert there.
            PestTracker.onMessage(message.getString());
        });
        // Forget pest plots when you leave the server.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PestTracker.reset());
    }
}
