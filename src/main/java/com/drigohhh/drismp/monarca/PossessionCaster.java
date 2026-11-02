package com.drigohhh.drismp.monarca;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.monarca.PossessionSpellEntity;
import com.drigohhh.drismp.network.PossessionHudPayload;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Posse do Absurdo, lado de quem conjura: o poder do NeoOrigins só roda /drismp_possess; daqui para frente é o DriSMP.
// Faz o raycast que marca o alvo, controla a recarga (que começa no disparo ou na interrupção, não no aperto da tecla,
// como seria no NeoOrigins) e interrompe a canalização se o conjurador sofrer qualquer dano.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class PossessionCaster {
    public static final int COOLDOWN_TICKS = 20 * 20;
    public static final int MISS_COOLDOWN_TICKS = 2 * 20;
    public static final double RANGE = 32;

    // gameTime em que a recarga de cada jogador termina (só no servidor)
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();

    private PossessionCaster() {}

    // Chamado pelo poder da Posse do Absurdo no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_possess")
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
    // Os próprios espectros são atravessados (a magia não faria nada neles).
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
                        && Spectres.ownerOf(entity) != player,
                eye.distanceToSqr(end));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    public static void startCooldown(ServerPlayer player, int ticks) {
        COOLDOWN_ENDS.put(player.getUUID(), player.level().getGameTime() + ticks);
        PossessionHudPayload.send(player, PossessionHud.COOLDOWN, ticks);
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

    // Ao entrar de novo no servidor, o HUD volta a mostrar a recarga que ainda falta
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            long remaining = remainingCooldown(player);
            if (remaining > 0) {
                PossessionHudPayload.send(player, PossessionHud.COOLDOWN, (int) remaining);
            }
        }
    }
}
