package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.client.InkZoneView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

// Servidor → cliente: uma área de tinta (inkling/InkZone). kind: FULL = a área inteira (para quem acabou de chegar perto),
// DELTA = só o que mudou, GONE = acabou. Cada coluna é um int (cell): x e z a partir do centro em 1 byte cada e a altura em
// 2. wallRadius: o raio da parede, com a zona fechada. FRIENDLY vale só para quem recebe: ele passa pela parede.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InkZonePayload(byte kind, int id, UUID owner, BlockPos center, int flags, float wallRadius, int[] added,
                             int[] removed) implements CustomPacketPayload {
    public static final byte FULL = 0;
    public static final byte DELTA = 1;
    public static final byte GONE = 2;
    public static final int CLOSED = 1;
    public static final int FRIENDLY = 2;
    public static final int EATEN = 4;
    public static final int BURNING = 8;
    private static final UUID NOBODY = new UUID(0L, 0L);

    public static final Type<InkZonePayload> TYPE = new Type<>(MeguSMPOrigins.id("ink_zone"));
    public static final StreamCodec<FriendlyByteBuf, InkZonePayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> payload.write(buffer), InkZonePayload::read);

    public static InkZonePayload full(int id, UUID owner, BlockPos center, int[] cells) {
        return new InkZonePayload(FULL, id, owner, center, 0, 0.0f, cells, new int[0]);
    }

    public static InkZonePayload delta(int id, UUID owner, BlockPos center, int[] added, int[] removed) {
        return new InkZonePayload(DELTA, id, owner, center, 0, 0.0f, added, removed);
    }

    public static InkZonePayload gone(int id) {
        return new InkZonePayload(GONE, id, NOBODY, BlockPos.ZERO, 0, 0.0f, new int[0], new int[0]);
    }

    public InkZonePayload with(int flags, float wallRadius) {
        return new InkZonePayload(this.kind, this.id, this.owner, this.center, flags, wallRadius, this.added, this.removed);
    }

    public static int cell(int x, int y, int z) {
        return (x & 0xFF) << 24 | (z & 0xFF) << 16 | y & 0xFFFF;
    }

    public static int cellX(int cell) {
        return cell >> 24;
    }

    public static int cellZ(int cell) {
        return (byte) (cell >> 16);
    }

    public static int cellY(int cell) {
        return (short) cell;
    }

    private void write(FriendlyByteBuf buffer) {
        buffer.writeByte(this.kind);
        buffer.writeVarInt(this.id);
        if (this.kind == GONE) {
            return;
        }
        buffer.writeUUID(this.owner);
        buffer.writeBlockPos(this.center);
        buffer.writeByte(this.flags);
        buffer.writeFloat(this.wallRadius);
        writeCells(buffer, this.added);
        writeCells(buffer, this.removed);
    }

    private static InkZonePayload read(FriendlyByteBuf buffer) {
        byte kind = buffer.readByte();
        int id = buffer.readVarInt();
        if (kind == GONE) {
            return gone(id);
        }
        return new InkZonePayload(kind, id, buffer.readUUID(), buffer.readBlockPos(), buffer.readByte(),
                buffer.readFloat(), readCells(buffer), readCells(buffer));
    }

    private static void writeCells(FriendlyByteBuf buffer, int[] cells) {
        buffer.writeVarInt(cells.length);
        for (int cell : cells) {
            buffer.writeInt(cell);
        }
    }

    private static int[] readCells(FriendlyByteBuf buffer) {
        int[] cells = new int[Mth.clamp(buffer.readVarInt(), 0, 8192)];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = buffer.readInt();
        }
        return cells;
    }

    @Override
    public Type<InkZonePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> InkZoneView.receive(payload));
    }
}
