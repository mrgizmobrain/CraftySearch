package com.craftysearch.test;

import com.craftysearch.CraftySearch;
import com.craftysearch.network.CraftRequestPayload;
import com.craftysearch.network.HelloPayload;
import com.craftysearch.network.OpenContainerPayload;
import com.craftysearch.network.PutAwayPayload;
import com.craftysearch.network.StorageUpdatePayload;
import com.craftysearch.network.SubscribePayload;
import com.craftysearch.network.TakePayload;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.Varint21LengthFieldPrepender;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Sends the mod's payloads the way a dedicated server would. Singleplayer writes and reads them too,
 * but skips the last steps, compressing and framing: a payload too big for a packet works there and
 * disconnects players on a real server. One that can't be written, or reads back differently, is caught
 * here with a message saying which.
 */
final class Wire extends ChannelOutboundHandlerAdapter {
    private static final Map<CustomPacketPayload.Type<?>, StreamCodec<RegistryFriendlyByteBuf, ? extends CustomPacketPayload>> CODECS = Map.of(
            HelloPayload.TYPE, HelloPayload.CODEC,
            StorageUpdatePayload.TYPE, StorageUpdatePayload.CODEC,
            SubscribePayload.TYPE, SubscribePayload.CODEC,
            CraftRequestPayload.TYPE, CraftRequestPayload.CODEC,
            TakePayload.TYPE, TakePayload.CODEC,
            PutAwayPayload.TYPE, PutAwayPayload.CODEC,
            OpenContainerPayload.TYPE, OpenContainerPayload.CODEC);
    /** A server's default {@code network-compression-threshold}. */
    private static final int COMPRESSION_THRESHOLD = 256;
    private static final List<String> PROBLEMS = new ArrayList<>();
    private static final Map<String, Integer> LARGEST = new ConcurrentHashMap<>();

    private final Supplier<RegistryAccess> sender;
    private final Supplier<RegistryAccess> receiver;

    private Wire(Supplier<RegistryAccess> sender, Supplier<RegistryAccess> receiver) {
        this.sender = sender;
        this.receiver = receiver;
    }

    /** The registries are asked for each time: the client gets new ones when it joins again. */
    static void install(Connection connection, Supplier<RegistryAccess> sender, Supplier<RegistryAccess> receiver) {
        Channel channel = (Channel) Game.field(connection, Connection.class, "channel");
        channel.pipeline().addLast("craftysearch_test_wire", new Wire(sender, receiver));
    }

    /** Fails if anything sent since the last call wouldn't have survived a real connection. */
    static void check() {
        synchronized (PROBLEMS) {
            if (PROBLEMS.isEmpty()) return;
            String problems = String.join("; ", PROBLEMS);
            PROBLEMS.clear();
            throw new AssertionError("On a dedicated server: " + problems);
        }
    }

    /** The biggest payload of a kind so far, in bytes before compression. */
    static int largest(CustomPacketPayload.Type<?> type) {
        return LARGEST.getOrDefault(type.id().getPath(), 0);
    }

    static void forgetSizes() {
        LARGEST.clear();
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        Object arriving = message;
        if (message instanceof ClientboundCustomPayloadPacket packet && CODECS.containsKey(packet.payload().type())) {
            arriving = new ClientboundCustomPayloadPacket(send(packet.payload()));
        } else if (message instanceof ServerboundCustomPayloadPacket packet && CODECS.containsKey(packet.payload().type())) {
            arriving = new ServerboundCustomPayloadPacket(send(packet.payload()));
        }
        super.write(context, arriving, promise);
    }

    @SuppressWarnings("unchecked")
    private CustomPacketPayload send(CustomPacketPayload payload) {
        String name = payload.type().id().getPath();
        ByteBuf bytes = Unpooled.buffer();
        try {
            StreamCodec<RegistryFriendlyByteBuf, CustomPacketPayload> codec =
                    (StreamCodec<RegistryFriendlyByteBuf, CustomPacketPayload>) CODECS.get(payload.type());
            codec.encode(new RegistryFriendlyByteBuf(bytes, sender.get()), payload);
            LARGEST.merge(name, bytes.readableBytes(), Math::max);
            frame(bytes.copy());
            CustomPacketPayload arrived = codec.decode(new RegistryFriendlyByteBuf(bytes, receiver.get()));
            if (bytes.isReadable()) throw new IllegalStateException(bytes.readableBytes() + " bytes left unread");
            return arrived;
        } catch (Exception e) {
            CraftySearch.LOGGER.error("[test] {} wouldn't have arrived", name, e);
            synchronized (PROBLEMS) {
                PROBLEMS.add(name + ": " + e.getMessage());
            }
            return payload;
        } finally {
            bytes.release();
        }
    }

    /** Vanilla's own last steps before a packet leaves; they throw if it's too big, which drops the connection. */
    private static void frame(ByteBuf packet) {
        EmbeddedChannel out = new EmbeddedChannel(new Varint21LengthFieldPrepender(), new CompressionEncoder(COMPRESSION_THRESHOLD));
        try {
            out.writeOutbound(packet);
        } finally {
            out.finishAndReleaseAll();
        }
    }
}
