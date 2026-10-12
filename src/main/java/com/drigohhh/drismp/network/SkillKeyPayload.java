package com.drigohhh.drismp.network;

import com.drigohhh.drismp.DriSMP;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// O NeoOrigins só avisa quando uma tecla de habilidade é apertada. Para magias que carregam enquanto a tecla
// está segura, o cliente do DriSMP manda se alguma tecla de habilidade do NeoOrigins (hotkey.N, skill_1..6,
// class_skill) está pressionada. O pacote sai no instante em que a tecla muda, antes da ativação do NeoOrigins
// (que só sai no tick seguinte), então um toque rápido já chega como "solta" quando a magia começa.
@EventBusSubscriber(modid = DriSMP.MODID)
public record SkillKeyPayload(boolean held) implements CustomPacketPayload {
    public static final Type<SkillKeyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "skill_key"));
    public static final StreamCodec<ByteBuf, SkillKeyPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(SkillKeyPayload::new, SkillKeyPayload::held);

    // Jogadores segurando alguma tecla de habilidade (só no servidor)
    private static final Set<UUID> HELD = new HashSet<>();

    public static boolean isHeld(Player player) {
        return HELD.contains(player.getUUID());
    }

    @Override
    public Type<SkillKeyPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, SkillKeyPayload::handle);
    }

    private static void handle(SkillKeyPayload payload, IPayloadContext context) {
        UUID player = context.player().getUUID();
        if (payload.held()) {
            HELD.add(player);
        } else {
            HELD.remove(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HELD.remove(event.getEntity().getUUID());
    }
}
