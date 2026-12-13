package me.hiresh.ifyousayablockthatblockisdeleted;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public record DeleteBlocksPayload(List<String> blockPaths) implements CustomPacketPayload {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(
            "ifyousayablockthatblockisdeleted",
            "delete_blocks"
    );

    public static final Type<DeleteBlocksPayload> TYPE = new Type<>(ID);

    public static final StreamCodec<FriendlyByteBuf, DeleteBlocksPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.blockPaths.size());
                for (String path : payload.blockPaths) {
                    buf.writeUtf(path);
                }
            },
            buf -> {
                int size = buf.readVarInt();
                List<String> list = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    list.add(buf.readUtf());
                }
                return new DeleteBlocksPayload(list);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}