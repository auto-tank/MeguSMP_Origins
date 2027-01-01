package com.drigohhh.megusmporigins.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O Defragmentation (DefragmentationEffect) que o Erasing me Erasing you deixa em quem atinge (e no Fragmentado, quando
// acerta alguém):
// - 60s com 2 corações de vida máxima e 4 de armadura a menos;
// - os efeitos bons que ele tinha saem e ficam guardados (nos dados do próprio ser, então sobrevivem a sair do jogo);
//   quando o Defragmentation acaba (ou é tirado), voltam com o tempo que tinham;
// - por 10s, nenhuma habilidade ativa das origens sai: os poderes do NeoOrigins rodam comandos /megusmp_origins_...,
//   e esses comandos são recusados (CommandEvent). No Fragmentado, os da própria Arayashiki continuam (ele ainda pode
//   guardar e embainhar).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Defragmentation {
    public static final int EFFECT_TICKS = 60 * 20;
    private static final int SILENCE_TICKS = 10 * 20;
    private static final String STASH_TAG = "megusmp_origins_defragmented_effects";
    private static final String COMMAND_PREFIX = "megusmp_origins_";
    // Os comandos da própria Arayashiki (o Fragmentado pode guardar e embainhar mesmo sem as outras habilidades)
    private static final Set<String> BLADE_COMMANDS = Set.of("megusmp_origins_arayashiki", "megusmp_origins_arayashiki_unsheathe");

    private record Silence(long until, boolean bladeAllowed) {}

    // Só no servidor: quem está sem habilidades e até quando (gameTime)
    private static final Map<UUID, Silence> SILENCED = new HashMap<>();

    private Defragmentation() {}

    // self: o próprio Fragmentado (os buffs da espada ficam e ele ainda usa os comandos dela)
    public static void apply(LivingEntity target, Entity source, boolean self) {
        stashBuffs(target, self);
        target.addEffect(new MobEffectInstance(FragmentadoRegistry.DEFRAGMENTATION, EFFECT_TICKS, 0, false, true, true),
                source);
        if (target instanceof ServerPlayer player) {
            SILENCED.put(player.getUUID(), new Silence(player.level().getGameTime() + SILENCE_TICKS, self));
        }
    }

    // Os efeitos bons saem e vão para a lista guardada (somando aos que já estavam lá)
    private static void stashBuffs(LivingEntity target, boolean self) {
        CompoundTag data = target.getPersistentData();
        ListTag stash = data.getList(STASH_TAG, Tag.TAG_COMPOUND);
        for (MobEffectInstance effect : List.copyOf(target.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() != MobEffectCategory.BENEFICIAL || effect.isInfiniteDuration()) {
                continue;
            }
            if (self && target instanceof ServerPlayer player && Arayashiki.isOwnBuff(player, effect)) {
                continue;
            }
            stash.add(effect.save());
            target.removeEffect(effect.getEffect());
        }
        if (!stash.isEmpty()) {
            data.put(STASH_TAG, stash);
        }
    }

    // O Defragmentation acabou ou foi tirado: os efeitos guardados voltam
    @SubscribeEvent
    public static void onExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null
                && event.getEffectInstance().getEffect().value() == FragmentadoRegistry.DEFRAGMENTATION.get()) {
            restore(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect().value() == FragmentadoRegistry.DEFRAGMENTATION.get()) {
            restore(event.getEntity());
        }
    }

    private static void restore(LivingEntity entity) {
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(STASH_TAG)) {
            return;
        }
        ListTag stash = data.getList(STASH_TAG, Tag.TAG_COMPOUND);
        data.remove(STASH_TAG);
        for (int i = 0; i < stash.size(); i++) {
            MobEffectInstance effect = MobEffectInstance.load(stash.getCompound(i));
            if (effect != null) {
                entity.addEffect(effect);
            }
        }
    }

    // ===== Sem habilidades =====

    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Silence silence = SILENCED.get(player.getUUID());
        if (silence == null) {
            return;
        }
        long left = silence.until() - player.level().getGameTime();
        if (left <= 0) {
            SILENCED.remove(player.getUUID());
            return;
        }
        String command = event.getParseResults().getReader().getString().trim();
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        String name = command.split(" ", 2)[0];
        if (!name.startsWith(COMMAND_PREFIX) || (silence.bladeAllowed() && BLADE_COMMANDS.contains(name))) {
            return;
        }
        event.setCanceled(true);
        player.displayClientMessage(Component.literal("Habilidades apagadas (" + (left + 19) / 20 + "s)")
                .withStyle(ChatFormatting.GRAY), true);
    }

    // Um corpo novo não traz o que ficou guardado
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            event.getEntity().getPersistentData().remove(STASH_TAG);
            SILENCED.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SILENCED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SILENCED.clear();
    }
}
