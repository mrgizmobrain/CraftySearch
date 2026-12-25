package com.craftysearch.server;

import com.craftysearch.ServerConfig;
import com.craftysearch.network.CraftRequestPayload;
import com.craftysearch.network.HelloPayload;
import com.craftysearch.network.ModPayloads;
import com.craftysearch.network.OpenContainerPayload;
import com.craftysearch.network.PutAwayPayload;
import com.craftysearch.network.SubscribePayload;
import com.craftysearch.network.TakePayload;
import com.craftysearch.server.protection.Protection;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Wires up server mode: the handshake, live data and crafting requests. */
public final class ServerHooks {
    private ServerHooks() {
    }

    public static void register() {
        // Only clients with the mod register the hello channel, so canSend doubles as the handshake.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            // A proxy can send a player back here without the old connection ever closing.
            forget(handler.player);
            ServerConfig config = ServerConfig.get();
            if (config.enabled && ServerPlayNetworking.canSend(handler.player, HelloPayload.TYPE)) {
                ServerPlayNetworking.send(handler.player,
                        new HelloPayload(ModPayloads.PROTOCOL_VERSION, config.maxRadius(handler.player), config.allowCrafting,
                                config.allowTakeAndPutAway, config.allowRemoteOpen));
            }
        });
        // Fabric calls this on the network's thread when the connection closes, and the server may be going through
        // the same maps right then.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
            // Unless they're back already, on a new connection.
            ServerPlayer now = server.getPlayerList().getPlayer(handler.player.getUUID());
            if (now == null || now == handler.player) forget(handler.player);
        }));
        // Receivers run on the server thread.
        ServerPlayNetworking.registerGlobalReceiver(SubscribePayload.TYPE, (payload, context) -> {
            if (ServerConfig.get().enabled) StorageSync.subscribe(context.player(), payload);
        });
        ServerPlayNetworking.registerGlobalReceiver(CraftRequestPayload.TYPE, (payload, context) ->
                RequestQueue.submit(context.player(), RequestQueue.CRAFT, (player, late) -> StorageCrafting.handle(player, payload)));
        // One for the cursor that had to wait goes into the inventory: with the screen closed since, it would be
        // left on a cursor nobody sees.
        ServerPlayNetworking.registerGlobalReceiver(TakePayload.TYPE, (payload, context) ->
                RequestQueue.submit(context.player(), RequestQueue.MOVE,
                        (player, late) -> StorageTransfer.take(player, late ? payload.intoInventory() : payload)));
        ServerPlayNetworking.registerGlobalReceiver(PutAwayPayload.TYPE, (payload, context) ->
                RequestQueue.submit(context.player(), RequestQueue.MOVE, (player, late) -> StorageTransfer.putAway(player, payload)));
        ServerPlayNetworking.registerGlobalReceiver(OpenContainerPayload.TYPE, (payload, context) ->
                RequestQueue.submit(context.player(), RequestQueue.MOVE, (player, late) -> RemoteOpen.open(player, payload)));
        ServerTickEvents.START_SERVER_TICK.register(RequestQueue::tick);
        ServerTickEvents.END_SERVER_TICK.register(StorageSync::tick);
        // Read the config again for every server start: in singleplayer that's every world joined,
        // so editing craftysearch-server.json and rejoining is enough.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            ServerConfig.load();
            Protection.init();
        });
        // Singleplayer reuses the JVM between worlds.
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            StorageSync.clear();
            RequestQueue.clear();
        });
    }

    private static void forget(ServerPlayer player) {
        StorageSync.remove(player);
        RequestQueue.forget(player);
    }
}
