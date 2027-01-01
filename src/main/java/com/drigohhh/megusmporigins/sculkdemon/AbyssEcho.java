package com.drigohhh.megusmporigins.sculkdemon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ShriekParticleOption;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Eco do Abismo (2ª habilidade do ArchWarden, o Sculk Demon Evoluído; /megusmp_origins_abyss_echo): o poder do
// NeoOrigins só roda o comando; daqui para frente é o MeguSMP Origins.
// - O batimento profano do Coração de Almas (o do Warden) soa e todos a até 16 blocos (o alcance da Audição Aguçada),
//   jogadores e mobs, menos os aliados dela (o time do FTB Teams) e os pets deles, ficam com Cegueira e Escuridão por 6s.
// - Enquanto ela estiver em combate (InCombat) e algum deles, ainda sob o Eco, estiver a até 16 blocos, ela tem Pressa II.
// - Não sai sob o Velho Selo (a ametista abafa o Coração) nem submersa na Assombração Subterrânea.
// - Recarga de 13s desde o uso, salva com o jogador; o relógio mostra os 6s do efeito e depois o resto da recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AbyssEcho {
    private static final double RADIUS = 16.0;
    private static final int EFFECT_TICKS = 6 * 20;
    private static final int COOLDOWN_TICKS = 13 * 20;
    private static final int HASTE_AMPLIFIER = 1;
    private static final int HASTE_TICKS = 30;
    private static final int HASTE_CHECK_INTERVAL = 10;

    // Só no servidor: quem cada ArchWarden pegou com o Eco e até quando (gameTime)
    private static final Map<UUID, Map<UUID, Long>> AFFECTED = new HashMap<>();

    private AbyssEcho() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_abyss_echo")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    tryUse(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void tryUse(ServerPlayer player) {
        if (!CorruptedHeart.isArchWarden(player) || !SkillClocks.freshPress(player, SkillClock.ABYSS_ECHO)) {
            return;
        }
        if (SubterraneanHaunt.isBurrowed(player)) {
            player.displayClientMessage(Component.literal("O Eco não sai debaixo da terra").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (OldSeal.isSealed(player)) {
            player.displayClientMessage(Component.literal("O Velho Selo abafa o seu Coração")
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(SculkDemonRegistry.ABYSS_ECHO_USED), COOLDOWN_TICKS,
                "Eco do Abismo")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        player.setData(SculkDemonRegistry.ABYSS_ECHO_USED, now);

        Map<UUID, Long> affected = AFFECTED.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS),
                e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
                        && !(e instanceof Player p && p.isCreative()) && !MediadorAllies.isAlly(player, e)
                        && e.distanceToSqr(player) <= RADIUS * RADIUS)) {
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, EFFECT_TICKS, 0), player);
            target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, EFFECT_TICKS, 0), player);
            affected.put(target.getUUID(), now + EFFECT_TICKS);
        }

        // O batimento do Coração de Almas, ouvido de longe, e o grito do sculk saindo dela
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                SoundSource.PLAYERS, 3.0f, 0.8f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_NEARBY_CLOSEST,
                SoundSource.PLAYERS, 2.0f, 0.9f);
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 4; i++) {
            batch.add(new ShriekParticleOption(i * 5), player.getX(), player.getY() + 0.5, player.getZ(),
                    1, 0.0, 0.0, 0.0, 0.0);
        }
        for (int i = 0; i < 32; i++) {
            double angle = i * Mth.TWO_PI / 32;
            batch.add(ParticleTypes.SCULK_SOUL, player.getX() + Math.cos(angle) * 2.5, player.getY() + 0.3,
                    player.getZ() + Math.sin(angle) * 2.5, 1, 0.0, 0.05, 0.0, 0.02);
        }
        batch.send();
    }

    // Pressa II enquanto ela está em combate e alguém sob o Eco está perto; o relógio a cada tick
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        syncClock(player);
        if (player.tickCount % HASTE_CHECK_INTERVAL != 0) {
            return;
        }
        Map<UUID, Long> affected = AFFECTED.get(player.getUUID());
        if (affected == null) {
            return;
        }
        long now = player.level().getGameTime();
        affected.values().removeIf(until -> until <= now);
        if (affected.isEmpty()) {
            AFFECTED.remove(player.getUUID());
            return;
        }
        if (!CorruptedHeart.isArchWarden(player) || !InCombat.isInCombat(player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        for (UUID id : affected.keySet()) {
            Entity target = level.getEntity(id);
            if (target != null && target.isAlive() && target.distanceToSqr(player) <= RADIUS * RADIUS) {
                player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, HASTE_TICKS, HASTE_AMPLIFIER, false, false, true));
                return;
            }
        }
    }

    private static void syncClock(ServerPlayer player) {
        long used = player.getData(SculkDemonRegistry.ABYSS_ECHO_USED);
        long now = player.level().getGameTime();
        long activeEnd = used != 0L && used + EFFECT_TICKS > now ? used + EFFECT_TICKS : 0L;
        long cooldownEnd = used == 0L ? 0L : used + COOLDOWN_TICKS;
        SkillClocks.sync(player, SkillClock.ABYSS_ECHO, CorruptedHeart.isArchWarden(player), activeEnd, EFFECT_TICKS,
                0L, 0, cooldownEnd, COOLDOWN_TICKS - EFFECT_TICKS);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        AFFECTED.remove(event.getEntity().getUUID());
    }
}
