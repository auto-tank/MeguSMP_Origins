package com.drigohhh.drismp.inacabado;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.network.SkillKeyPayload;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Fora do Rascunho: o poder do NeoOrigins só roda /drismp_out_of_draft; o estado dura enquanto a tecla de habilidade
// estiver segura (ver SkillKeyPayload). Nesse tempo o jogador fica bem lento, não toma nem causa dano.
// A partir de 4s ele começa a se desfazer: 2 de dano no 4º segundo, 4 no 5º, 8 no 6º... direto na vida.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class OutOfDraft {
    public static final ResourceKey<DamageType> UNRAVELING =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "unraveling"));

    public static final int SAFE_TICKS = 4 * 20;
    public static final int DAMAGE_INTERVAL_TICKS = 20;
    public static final float FIRST_DAMAGE = 2.0f;

    // Jogador intangível → há quantos ticks está nesse estado (só no servidor)
    private static final Map<UUID, Integer> ACTIVE = new HashMap<>();

    private OutOfDraft() {}

    // Chamado pelo poder do Fora do Rascunho no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_out_of_draft")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    start(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void start(ServerPlayer player) {
        if (ACTIVE.putIfAbsent(player.getUUID(), 0) == null) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    public static void stop(Player player) {
        if (ACTIVE.remove(player.getUUID()) != null) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 1.2f);
        }
    }

    public static boolean isActive(Player player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Integer>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Integer> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isDeadOrDying() || !SkillKeyPayload.isHeld(player)) {
                it.remove();
                if (player != null) {
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 1.2f);
                }
                continue;
            }
            int ticks = entry.getValue() + 1;
            entry.setValue(ticks);

            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 4, false, false, true));
            if (ticks % 4 == 0) {
                ((ServerLevel) player.level()).sendParticles(ParticleTypes.WHITE_ASH,
                        player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.3, 0.6, 0.3, 0.0);
            }
            if (ticks >= SAFE_TICKS && (ticks - SAFE_TICKS) % DAMAGE_INTERVAL_TICKS == 0) {
                // 2, 4, 8, 16... (expoente limitado só para não estourar o float)
                int step = Math.min((ticks - SAFE_TICKS) / DAMAGE_INTERVAL_TICKS, 30);
                player.hurt(unraveling(player), FIRST_DAMAGE * (1 << step));
            }
        }
    }

    private static DamageSource unraveling(Entity entity) {
        return new DamageSource(entity.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(UNRAVELING));
    }

    // Intangível: nada causa dano nele (só o próprio desfazer, o void e o /kill), e ele não causa dano em nada
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(UNRAVELING)) {
            // Direto na vida: os corações de absorção não seguram o desfazer
            event.addReductionModifier(DamageContainer.Reduction.ABSORPTION, (container, reduction) -> 0);
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (event.getEntity() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().getEntity() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (isActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
