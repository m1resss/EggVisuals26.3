package egg.client.liteapi;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record LiteApiPayload(byte[] data) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<LiteApiPayload> ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("liteapi", "feature-control"));

    public static final StreamCodec<FriendlyByteBuf, LiteApiPayload> CODEC = CustomPacketPayload.codec(
            (value, buf) -> buf.writeBytes(value.data()),
            buf -> {
                byte[] bytes = new byte[buf.readableBytes()];
                buf.readBytes(bytes);
                return new LiteApiPayload(bytes);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
