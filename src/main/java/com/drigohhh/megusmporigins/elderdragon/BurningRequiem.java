package com.drigohhh.megusmporigins.elderdragon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Burning Requiem: o poder do NeoOrigins só roda /megusmp_origins_burning_requiem. A recarga de 5 min (contada a partir do uso)
// é do MeguSMP Origins (ver SkillClocks). O Dragão Ancestral toma a carne do Chooser por 1 minuto: Regeneração I, Força I e
// metade do dano de explosões, com cauda, chifres e escamas (o atributo megusmp_origins:dragon_form, sincronizado, que o
// DragonFormLayer desenha).
// Ao acabar: Fraqueza II, Lentidão II e Fome II por 30s.
// - O fim fica salvo com o jogador (FORM_END): sair do jogo no meio não pula o preço, e voltar antes do fim continua a
//   forma de onde parou.
// - Morrer encerra a forma sem o preço (os efeitos já somem na morte). Perder a origem também, sem o preço.
// - O relógio acima da fome (SkillClock.BURNING_REQUIEM, com a cabeça de dragão): o tempo da forma, depois o do preço e
//   por fim o que falta da recarga. O uso e o fim do preço ficam salvos com o jogador (FORM_USED e PRICE_END), para a
//   recarga e o relógio continuarem certos depois de sair do jogo. Tomar leite (sem nenhum dos três efeitos) acaba o
//   relógio do preço na hora.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class BurningRequiem {
    public static final int DURATION_TICKS = 60 * 20;
    private static final int PRICE_TICKS = 30 * 20;
    private static final int COOLDOWN_TICKS = 5 * 60 * 20;
    // A fase da recarga de quem passou pela forma e pelo preço inteiros
    private static final int COOLDOWN_PHASE_TICKS = COOLDOWN_TICKS - DURATION_TICKS - PRICE_TICKS;
    private static final float EXPLOSION_FACTOR = 0.5f;
    private static final int EMBER_INTERVAL = 4;
    private static final ResourceLocation FORM_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "burning_requiem");

    private BurningRequiem() {}

    public static boolean isActive(ServerPlayer player) {
        return player.getData(ElderDragonRegistry.FORM_END) != 0L;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_burning_requiem")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    start(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void start(ServerPlayer player) {
        if (!Ignidraco.isChooser(player) || !SkillClocks.freshPress(player, SkillClock.BURNING_REQUIEM) || isActive(player)
                || player.isSpectator()
                || SkillClocks.refuseIfCooling(player, player.getData(ElderDragonRegistry.FORM_USED), COOLDOWN_TICKS, "Burning Requiem")) {
            return;
        }
        long now = player.level().getGameTime();
        player.setData(ElderDragonRegistry.FORM_END, now + DURATION_TICKS);
        player.setData(ElderDragonRegistry.FORM_USED, now);
        player.setData(ElderDragonRegistry.PRICE_END, 0L);
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, DURATION_TICKS, 0));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, DURATION_TICKS, 0));
        setForm(player, true);
        player.displayClientMessage(Component.literal("O Dragão Ancestral desce do plano astral e toma a sua carne")
                .withStyle(ChatFormatting.GOLD), true);
        play(player, SoundEvents.ENDER_DRAGON_GROWL, 0.8f, 1.3f);
        play(player, SoundEvents.BLAZE_SHOOT, 1.0f, 0.6f);
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY(1.0), player.getZ(), 60, 0.5, 0.9, 0.5, 0.08);
        level.sendParticles(ParticleTypes.LAVA, player.getX(), player.getY(0.5), player.getZ(), 12, 0.4, 0.5, 0.4, 0.0);
    }

    // Fim do minuto: a forma some e o preço é cobrado
    private static void finish(ServerPlayer player) {
        stop(player);
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, PRICE_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, PRICE_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.HUNGER, PRICE_TICKS, 1));
        player.setData(ElderDragonRegistry.PRICE_END, player.level().getGameTime() + PRICE_TICKS);
        player.displayClientMessage(Component.literal("O Dragão Ancestral retorna ao plano astral, e cobra o seu preço")
                .withStyle(ChatFormatting.DARK_RED), true);
        play(player, SoundEvents.FIRE_EXTINGUISH, 1.0f, 0.7f);
        play(player, SoundEvents.ENDER_DRAGON_FLAP, 0.8f, 0.7f);
        player.serverLevel().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY(0.6), player.getZ(),
                30, 0.4, 0.6, 0.4, 0.02);
    }

    private static void stop(ServerPlayer player) {
        player.setData(ElderDragonRegistry.FORM_END, 0L);
        setForm(player, false);
    }

    private static void setForm(ServerPlayer player, boolean on) {
        AttributeInstance form = player.getAttribute(ElderDragonRegistry.DRAGON_FORM);
        if (form == null) {
            return;
        }
        if (on && form.getModifier(FORM_ID) == null) {
            form.addTransientModifier(new AttributeModifier(FORM_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        } else if (!on && form.getModifier(FORM_ID) != null) {
            form.removeModifier(FORM_ID);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long end = player.getData(ElderDragonRegistry.FORM_END);
        if (end == 0L) {
            setForm(player, false);
        } else if (!Ignidraco.isChooser(player)) {
            stop(player);
        } else if (player.level().getGameTime() >= end) {
            finish(player);
        } else {
            // Voltando ao jogo (ou depois de mudar de mundo) a forma continua
            setForm(player, true);
            if (player.tickCount % EMBER_INTERVAL == 0 && !player.isInvisible()) {
                player.serverLevel().sendParticles(ParticleTypes.SMALL_FLAME, player.getX(), player.getY(0.45),
                        player.getZ(), 1, 0.3, 0.3, 0.3, 0.005);
            }
        }
        syncClock(player);
    }

    // ===== O relógio =====

    private static void syncClock(ServerPlayer player) {
        boolean chooser = Ignidraco.isChooser(player);
        long priceEnd = player.getData(ElderDragonRegistry.PRICE_END);
        if (priceEnd != 0L && (priceEnd <= player.level().getGameTime() || !paying(player))) {
            priceEnd = 0L;
            player.setData(ElderDragonRegistry.PRICE_END, 0L);
        }
        long used = player.getData(ElderDragonRegistry.FORM_USED);
        SkillClocks.sync(player, SkillClock.BURNING_REQUIEM, chooser, player.getData(ElderDragonRegistry.FORM_END),
                DURATION_TICKS, priceEnd, PRICE_TICKS, used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_PHASE_TICKS);
    }

    // Ainda com algum dos efeitos do preço (o leite tira todos)
    private static boolean paying(ServerPlayer player) {
        return player.hasEffect(MobEffects.WEAKNESS) || player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                || player.hasEffect(MobEffects.HUNGER);
    }

    // Metade do dano de qualquer explosão (creeper, TNT, cristal do End, âncora...)
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getSource().is(DamageTypeTags.IS_EXPLOSION)
                && isActive(player)) {
            event.setAmount(event.getAmount() * EXPLOSION_FACTOR);
        }
    }

    // Morrer encerra a forma e o preço (os efeitos somem na morte); a recarga continua
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (isActive(player)) {
                stop(player);
            }
            player.setData(ElderDragonRegistry.PRICE_END, 0L);
        }
    }


    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
