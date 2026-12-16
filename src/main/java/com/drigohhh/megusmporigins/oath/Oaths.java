package com.drigohhh.megusmporigins.oath;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.anjo.Angels;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.registry.oath.OathRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O que a Maçã Divina de um Deus faz, pelo juramento de quem come:
// - sem juramento: jura àquele Deus (sem os efeitos da maçã) e o servidor todo lê "Fulano jurou a devoção de sua fé
//   a Caelum, o Deus Celeste" (o Deus na cor dele). Anjo (qualquer raça de Anjo, ver Angels) jura em segredo: sem
//   anúncio, só ele lê a devoção;
// - jurado ao mesmo Deus: os efeitos da maçã encantada, com os bônus do Deus no lugar da Resistência ao Fogo;
// - fruta de um Deus do Overworld de quem jurou a outro Deus (do Overworld ou não): morre na hora;
// - fruta de Mephistopheles ou da Ender Goddess de quem jurou a um Deus do Overworld: troca de juramento (a traição),
//   e todos leem "Alguém traiu a devoção do seu Deus" e ouvem o cave2;
// - fruta de Mephistopheles de quem jurou à Ender Goddess (ou o contrário): troca de juramento, sem traição.
// Se o NeoOrigins recusar o juramento, nada é anunciado e o motivo vai para o log.
// O juramento é aplicado pelo comando do NeoOrigins (/neoorigins set na camada megusmp_origins:oath; o /origin é o mesmo
// comando, mas o nome pode colidir com o de outros mods), o mesmo que a staff usa para
// os nativos e os anjos (e para trocar ou quebrar juramentos: o mod não impõe regra nenhuma nas trocas da staff).
// O nome de quem jurou fica com a cor do Deus no chat, no Tab e acima da cabeça (NameFormat; no cliente, OathClient).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Oaths {
    public static final ResourceKey<DamageType> DIVINE_WRATH =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "divine_wrath"));
    private static final String LAYER = "megusmp_origins:oath";
    // A maçã encantada: Regeneração II por 20s, Absorção IV por 2 min e Resistência I por 5 min; os bônus do Deus
    // duram os 5 min da Resistência ao Fogo que eles substituem
    private static final int REGENERATION_TICKS = 20 * 20;
    private static final int ABSORPTION_TICKS = 2 * 60 * 20;
    private static final int BLESSING_TICKS = 5 * 60 * 20;
    private static final int REFRESH_INTERVAL = 20;

    // Só no servidor: o juramento com que o nome de cada um foi pintado por último
    private static final Map<UUID, Integer> PAINTED = new HashMap<>();

    private Oaths() {}

    public static void eat(ServerPlayer player, Oath god) {
        Oath current = Oath.of(player);
        if (current == null) {
            if (swear(player, god)) {
                if (Angels.isAngel(player)) {
                    // Anjo (qualquer raça de Anjo): o juramento é em segredo, para não revelar quem é Anjo; só ele lê
                    player.sendSystemMessage(Component.literal(god.devotion).withStyle(style -> style.withColor(god.color)));
                } else {
                    announce(player.server, Component.literal(player.getGameProfile().getName() + " jurou a devoção de sua fé a ")
                            .append(Component.literal(god.title).withStyle(style -> style.withColor(god.color))));
                }
            }
        } else if (current == god) {
            bless(player, god);
        } else if (god.overworld) {
            // Os Deuses do Overworld não aceitam quem serve a outro Deus
            PlayerReviveCompat.killNow(player, new DamageSource(player.level().registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DIVINE_WRATH)));
        } else if (swear(player, god)) {
            // A traição só existe de um Deus do Overworld para um das outras dimensões; entre Mephistopheles e a Ender
            // Goddess a troca é sem traição
            if (current.overworld) {
                betrayal(player.server);
            }
            player.sendSystemMessage(Component.literal(god.devotion).withStyle(style -> style.withColor(god.color)));
        }
    }

    // Pelo comando do NeoOrigins, como faria a staff. O jogador vai pelo nome: o argumento de jogador recusa UUIDs (o
    // vanilla trata um UUID como "qualquer entidade"). Diz se deu certo; se não, o motivo vai para o log.
    private static boolean swear(ServerPlayer player, Oath god) {
        MinecraftServer server = player.server;
        String command = "neoorigins set " + player.getGameProfile().getName() + " " + LAYER + " " + god.origin();
        List<String> failures = new ArrayList<>();
        CommandSource output = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                failures.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return false;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        boolean[] succeeded = {true};
        CommandSourceStack source = server.createCommandSourceStack().withSource(output).withPermission(4)
                .withCallback((success, result) -> succeeded[0] = success);
        server.getCommands().performPrefixedCommand(source, command);
        if (!succeeded[0] || !failures.isEmpty()) {
            MeguSMPOrigins.LOGGER.error("[MeguSMP Origins] O juramento não foi aplicado ({}): {}", command, String.join(" / ", failures));
            player.displayClientMessage(Component.literal("O juramento falhou: avise a staff").withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    // O Construto dos Anjos (Angels) não acumula: o efeito que ele já tem fica como está, só os que acabaram voltam
    private static void bless(ServerPlayer player, Oath god) {
        boolean stack = !Angels.isConstruct(player);
        give(player, stack, new MobEffectInstance(MobEffects.REGENERATION, REGENERATION_TICKS, 1));
        give(player, stack, new MobEffectInstance(MobEffects.ABSORPTION, ABSORPTION_TICKS, 3));
        give(player, stack, new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, BLESSING_TICKS, 0));
        switch (god) {
            case CAELUM -> {
                give(player, stack, new MobEffectInstance(MobEffects.SLOW_FALLING, BLESSING_TICKS, 0));
                give(player, stack, new MobEffectInstance(MobEffects.JUMP, BLESSING_TICKS, 1));
            }
            case GAIA -> {
                player.getFoodData().setFoodLevel(20);
                player.getFoodData().setSaturation(20.0f);
                give(player, stack, new MobEffectInstance(MobEffects.DIG_SPEED, BLESSING_TICKS, 0));
            }
            case EBALON -> {
                give(player, stack, new MobEffectInstance(MobEffects.WATER_BREATHING, BLESSING_TICKS, 0));
                give(player, stack, new MobEffectInstance(MobEffects.DOLPHINS_GRACE, BLESSING_TICKS, 0));
            }
            case MEPHISTOPHELES -> {
                give(player, stack, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, BLESSING_TICKS, 0));
                give(player, stack, new MobEffectInstance(MobEffects.DAMAGE_BOOST, BLESSING_TICKS, 0));
            }
            case ENDER_GODDESS -> {
                give(player, stack, new MobEffectInstance(MobEffects.NIGHT_VISION, BLESSING_TICKS, 0));
                give(player, stack, new MobEffectInstance(MobEffects.MOVEMENT_SPEED, BLESSING_TICKS, 1));
            }
        }
    }

    private static void give(ServerPlayer player, boolean stack, MobEffectInstance effect) {
        if (stack || !player.hasEffect(effect.getEffect())) {
            player.addEffect(effect);
        }
    }

    // Ninguém sabe quem foi: a mensagem e o cave2 vão para todos, em qualquer lugar (no volume Geral)
    private static void betrayal(MinecraftServer server) {
        announce(server, Component.literal("Alguém traiu a devoção do seu Deus...").withStyle(ChatFormatting.DARK_RED));
        for (ServerPlayer listener : server.getPlayerList().getPlayers()) {
            listener.playNotifySound(OathRegistry.BETRAYAL.get(), SoundSource.MASTER, 1.0f, 1.0f);
        }
    }

    private static void announce(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }

    // ===== A cor do nome =====

    // Vale nos dois lados (o atributo do juramento é sincronizado): o nome no chat e acima da cabeça. Por último, para
    // pintar por cima do nome que outros mods (ranks, apelidos) montarem
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onNameFormat(PlayerEvent.NameFormat event) {
        Oath oath = Oath.of(event.getEntity());
        if (oath != null) {
            event.setDisplayname(event.getDisplayname().copy().withColor(oath.color));
        }
    }

    // O nome no Tab
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTabListNameFormat(PlayerEvent.TabListNameFormat event) {
        Player player = event.getEntity();
        Oath oath = Oath.of(player);
        if (oath != null) {
            Component name = event.getDisplayName() != null ? event.getDisplayName() : player.getDisplayName();
            event.setDisplayName(name.copy().withColor(oath.color));
        }
    }

    // O nome é guardado depois de montado: quando o juramento muda (fruta, staff, ao entrar), monta de novo
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % REFRESH_INTERVAL != 0) {
            return;
        }
        int oath = (int) player.getAttributeValue(OathRegistry.OATH);
        Integer painted = PAINTED.put(player.getUUID(), oath);
        if (painted == null || painted != oath) {
            player.refreshDisplayName();
            player.refreshTabListName();
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PAINTED.remove(event.getEntity().getUUID());
    }

    // Ao renascer o jogador é um objeto novo, que monta o nome antes do NeoOrigins devolver o juramento: pinta de novo
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        PAINTED.remove(event.getEntity().getUUID());
    }
}
