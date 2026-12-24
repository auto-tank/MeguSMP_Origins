package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.monarca.PossessionSpellEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.PossessionHudPayload;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Posse do Absurdo, lado de quem conjura: o poder do NeoOrigins só roda /megusmp_origins_possess; daqui para frente é o MeguSMP Origins.
// Faz o raycast que marca o alvo, controla a recarga (que começa no disparo ou na interrupção, não no aperto da tecla,
// como seria no NeoOrigins) e interrompe a canalização se o conjurador sofrer qualquer dano.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class PossessionCaster {
    public static final int COOLDOWN_TICKS = 20 * 20;
    public static final int MISS_COOLDOWN_TICKS = 2 * 20;
    public static final double RANGE = 32;

    // gameTime em que a recarga de cada jogador termina (só no servidor)
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();
    // A duração da última recarga de cada um (20s ou 2s), para o anel do relógio começar cheio
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();

    private PossessionCaster() {}

    // Chamado pelo poder da Posse do Absurdo no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_possess")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void cast(ServerPlayer player) {
        // Segundo aperto: solta a magia que está canalizando
        if (PossessionSpellEntity.isCharging(player)) {
            PossessionSpellEntity.release(player);
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Posse do Absurdo em recarga ("
                    + (remaining + 19) / 20 + "s)"), true);
            return;
        }

        LivingEntity target = raycast(player);
        if (target == null) {
            startCooldown(player, MISS_COOLDOWN_TICKS);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.2f);
            return;
        }
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.VEX_AMBIENT, SoundSource.PLAYERS, 1.0f, 0.5f);
        PossessionSpellEntity.start(player, target);
    }

    // Mesmo alcance do antigo raycast do NeoOrigins: 32 blocos, parando no primeiro bloco sólido.
    // Os aliados (time do FTB Teams), os bichos deles e os espectros são atravessados.
    @Nullable
    private static LivingEntity raycast(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(RANGE));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }

        AABB area = player.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, area,
                entity -> entity instanceof LivingEntity && entity.isPickable() && !entity.isSpectator()
                        && !MediadorAllies.isAlly(player, entity),
                eye.distanceToSqr(end));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    // A barra embaixo da mira fica só com a canalização (some aqui); a recarga aparece no relógio acima da fome
    public static void startCooldown(ServerPlayer player, int ticks) {
        COOLDOWN_ENDS.put(player.getUUID(), player.level().getGameTime() + ticks);
        COOLDOWN_PHASE.put(player.getUUID(), ticks);
        PossessionHudPayload.send(player, PossessionHud.NONE, 0);
    }

    public static boolean isMonarca(Player player) {
        return player.getAttributeValue(MonarcaRegistry.MONARCA) > 0;
    }

    // O relógio acima da fome: só a recarga, em cinza (20s depois do disparo ou da interrupção, 2s errando o alvo)
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SkillClocks.sync(player, SkillClock.POSSESSION, isMonarca(player), 0L, 0, 0L, 0,
                    player.level().getGameTime() + remainingCooldown(player),
                    COOLDOWN_PHASE.getOrDefault(player.getUUID(), COOLDOWN_TICKS));
        }
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : Math.max(0, end - player.level().getGameTime());
    }

    // Qualquer dano (inclusive queda, fogo e veneno, e o que só tirou corações de absorção) interrompe a canalização
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && PossessionSpellEntity.isCharging(player)
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            PossessionSpellEntity.interrupt(player);
        }
    }

    // Ao entrar de novo no servidor, o relógio volta sozinho com a recarga que ainda falta (SkillClocks manda de novo)
}
