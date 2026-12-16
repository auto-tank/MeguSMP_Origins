package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O NeoOrigins só avisa quando uma tecla de habilidade é apertada. Para magias que carregam enquanto a tecla
// está segura, o cliente do MeguSMP Origins manda se alguma tecla de habilidade do NeoOrigins (hotkey.N, skill_1..6,
// class_skill) está pressionada. O pacote sai no instante em que a tecla muda, antes da ativação do NeoOrigins
// (que só sai no tick seguinte), então um toque rápido já chega como "solta" quando a magia começa.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record SkillKeyPayload(boolean held) implements CustomPacketPayload {
    public static final Type<SkillKeyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "skill_key"));
    public static final StreamCodec<ByteBuf, SkillKeyPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(SkillKeyPayload::new, SkillKeyPayload::held);

    // Jogadores segurando alguma tecla de habilidade (só no servidor)
    private static final Set<UUID> HELD = new HashSet<>();
    // Quantas vezes cada jogador apertou (de solta para segura) uma tecla de habilidade. A repetição do teclado ao
    // segurar a tecla não conta, porque o cliente só manda o pacote quando o estado muda.
    private static final Map<UUID, Integer> PRESSES = new HashMap<>();

    public static boolean isHeld(Player player) {
        return HELD.contains(player.getUUID());
    }

    public static int presses(Player player) {
        return PRESSES.getOrDefault(player.getUUID(), 0);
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
            if (HELD.add(player)) {
                PRESSES.merge(player, 1, Integer::sum);
            }
        } else {
            HELD.remove(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HELD.remove(event.getEntity().getUUID());
        PRESSES.remove(event.getEntity().getUUID());
    }
}
