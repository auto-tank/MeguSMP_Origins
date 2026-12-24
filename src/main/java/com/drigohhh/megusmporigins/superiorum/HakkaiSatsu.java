package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.superiorum.BloodCompassEntity;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.skyborn.Skyborn;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Kekkijutsu Tenkai: Hakkai Satsu (tecla 1 do Superior Um; o poder do NeoOrigins só roda /megusmp_origins_hakkai_satsu).
// Só à noite (ver SuperiorUm.phaseOf). Abre no chão a bússola de sangue (BloodCompassEntity, 8x8 blocos, 30s), com a
// flauta e o sangue borbulhando; quem estiver nela fica lento. Na dona, por DURATION_TICKS (2 min): Resistência IV,
// Resistência ao Fogo, Brilho (todos a veem) e +3 blocos de alcance (criaturas e blocos), e ela recupera 4 corações na
// hora. Os efeitos voltam se forem tirados (leite) enquanto a técnica durar; morrer a encerra (HAKKAI_END não passa para o
// corpo novo). Recarga: COOLDOWN_TICKS (3 min) desde o uso, mostrada no relógio depois dos 2 min (SuperiorUmClocks).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HakkaiSatsu {
    public static final int DURATION_TICKS = 2 * 60 * 20;
    public static final int COOLDOWN_TICKS = 3 * 60 * 20;
    private static final float HEAL = 8.0f;
    private static final double EXTRA_REACH = 3.0;
    private static final int CHECK_INTERVAL = 10;
    private static final ResourceLocation ENTITY_REACH_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "hakkai_satsu_entity_reach");
    private static final ResourceLocation BLOCK_REACH_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "hakkai_satsu_block_reach");
    static final String NAME = "Hakkai Satsu";

    private HakkaiSatsu() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_hakkai_satsu")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // O fim da técnica (gameTime), ou 0 se ela não estiver ativa
    public static long activeEnd(ServerPlayer player) {
        long end = player.getData(SuperiorUmRegistry.HAKKAI_END);
        return end > player.level().getGameTime() ? end : 0L;
    }

    private static void use(ServerPlayer player) {
        if (!SuperiorUm.isSuperiorUm(player) || !SkillClocks.freshPress(player, SkillClock.HAKKAI_SATSU)
                || !SuperiorUm.canAct(player)) {
            return;
        }
        SkillClocks.clampStoredTime(player, SuperiorUmRegistry.HAKKAI_USED, 0L);
        SkillClocks.clampStoredTime(player, SuperiorUmRegistry.HAKKAI_END, DURATION_TICKS);
        if (SkillClocks.refuseIfCooling(player, player.getData(SuperiorUmRegistry.HAKKAI_USED), COOLDOWN_TICKS, NAME)
                || SuperiorUm.refuseUnlessNight(player, NAME)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        player.setData(SuperiorUmRegistry.HAKKAI_USED, now);
        player.setData(SuperiorUmRegistry.HAKKAI_END, now + DURATION_TICKS);
        player.heal(HEAL);
        applyEffects(player, DURATION_TICKS);
        setReach(player, true);

        // A bússola no chão debaixo dela
        BlockPos ground = Skyborn.groundAt(level, player.position());
        Vec3 feet = new Vec3(player.getX(), ground.getY(), player.getZ());
        BloodCompassEntity.spawn(level, feet, player);

        // O estrondo da técnica se abrindo e o sangue jorrando do desenho
        SuperiorUm.sound(level, feet, SoundEvents.WARDEN_SONIC_CHARGE, 1.4f, 0.6f);
        SuperiorUm.sound(level, feet, SoundEvents.BEACON_ACTIVATE, 1.4f, 0.5f);
        SuperiorUm.sound(level, feet, SoundEvents.WITHER_SHOOT, 0.7f, 0.5f);
        SuperiorUm.sound(level, feet, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 1.0f, 0.5f);
        Skyborn.farParticles(level, SuperiorUm.BLOOD_DUST, feet.x, feet.y + 0.3, feet.z, 60, 2.2, 0.15, 2.2, 0.0);
        level.sendParticles(ParticleTypes.CRIMSON_SPORE, feet.x, feet.y + 1.0, feet.z, 40, 2.5, 1.0, 2.5, 0.02);
        level.sendParticles(SuperiorUm.GOLD_DUST, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.8, 0.4, 0.0);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, feet, 0.45f, 40.0);
    }

    // Os efeitos da técnica até o fim dela (ticks = o que falta)
    private static void applyEffects(ServerPlayer player, int ticks) {
        keep(player, MobEffects.DAMAGE_RESISTANCE, 3, ticks);
        keep(player, MobEffects.FIRE_RESISTANCE, 0, ticks);
        keep(player, MobEffects.GLOWING, 0, ticks);
    }

    // Dá o efeito se ele não estiver lá (ou estiver mais fraco ou mais curto que o que falta da técnica)
    private static void keep(ServerPlayer player, Holder<MobEffect> effect, int amplifier, int ticks) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null || current.getAmplifier() < amplifier
                || (current.getAmplifier() == amplifier && !current.isInfiniteDuration() && current.getDuration() < ticks - CHECK_INTERVAL * 2)) {
            player.addEffect(new MobEffectInstance(effect, ticks, amplifier, false, false, true));
        }
    }

    private static void setReach(ServerPlayer player, boolean on) {
        setModifier(player, Attributes.ENTITY_INTERACTION_RANGE, ENTITY_REACH_ID, on);
        setModifier(player, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH_ID, on);
    }

    private static void setModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, boolean on) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        if (on) {
            if (!instance.hasModifier(id)) {
                instance.addTransientModifier(new AttributeModifier(id, EXTRA_REACH, AttributeModifier.Operation.ADD_VALUE));
            }
        } else {
            instance.removeModifier(id);
        }
    }

    // Enquanto a técnica durar (também depois de sair e voltar): o alcance e os efeitos. Acabou: o alcance volta.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL != 0) {
            return;
        }
        long end = activeEnd(player);
        boolean active = end > 0L && player.isAlive() && SuperiorUm.isSuperiorUm(player);
        setReach(player, active);
        if (active) {
            applyEffects(player, (int) (end - player.level().getGameTime()));
        }
    }
}
