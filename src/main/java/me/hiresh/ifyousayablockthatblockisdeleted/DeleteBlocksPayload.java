package me.hiresh.ifyousayablockthatblockisdeleted;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record DeleteBlocksPayload(String blockPath) implements CustomPacketPayload {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(
            "ifyousayablockthatblockisdeleted",
            "delete_blocks"
    );

    public static final Type<DeleteBlocksPayload> TYPE = new Type<>(ID);

    public static final StreamCodec<FriendlyByteBuf, DeleteBlocksPayload> CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeUtf(payload.blockPath),
            buf -> new DeleteBlocksPayload(buf.readUtf())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}