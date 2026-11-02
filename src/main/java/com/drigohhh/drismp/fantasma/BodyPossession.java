package com.drigohhh.drismp.fantasma;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.network.PossessionClockPayload;
import com.drigohhh.drismp.registry.fantasma.FantasmaRegistry;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Possessão (skill 1 do Fantasma): o poder do NeoOrigins só roda /drismp_fantasma_possession.
// Só funciona na forma espectral e só em mobs hostis (nunca em jogadores). Ao apertar, o mob na mira fica preso a uma
// canalização de 0,5s (as almas vão saindo do Fantasma até ele); se o mob sumir, morrer antes ou sair do alcance, ela
// se perde. No fim da canalização o mob leva 30 de dano (a vida inteira de um zumbi e mais um pouco, ignorando
// armadura, encantamentos e o tempo de invulnerabilidade). Se morrer, o corpo some na hora e o Fantasma assume o lugar
// dele, na mesma posição e olhando para o mesmo lado, já fora da forma espectral. Os drops e o XP do mob ficam
// guardados (PossessedRemains) e só caem quando o corpo explode, depois de 1 hora (só conta com ele online), e ele
// volta à forma espectral. Morrer também acaba com a possessão: os drops caem onde ele morreu e ele renasce na forma
// espectral. O tempo que falta aparece no relógio acima da fome (PossessionClockHud).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class BodyPossession {
    public static final ResourceKey<DamageType> POSSESSION =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "possession"));

    public static final float DAMAGE = 30.0f;
    public static final int DURATION_TICKS = 60 * 60 * 20;
    public static final int CHANNEL_TICKS = 10;
    // Mesmo alcance da Posse do Absurdo (Monarca): 32 blocos, parando no primeiro bloco sólido
    private static final double RANGE = 32;
    // Folga para o mob que anda um pouco durante a canalização
    private static final double CHANNEL_KEEP_RANGE = RANGE + 4;

    private static final class Channel {
        final Mob target;
        int ticks;

        Channel(Mob target) {
            this.target = target;
        }
    }

    // Quem está canalizando → o mob que vai possuir (só no servidor)
    private static final Map<UUID, Channel> CHANNELING = new HashMap<>();

    // Mob que está levando o golpe da Possessão agora: os drops e o XP dele são pegos aqui em vez de cair no chão
    @Nullable private static LivingEntity capturing;
    private static final List<ItemStack> capturedItems = new ArrayList<>();
    private static int capturedExperience;

    private BodyPossession() {}

    // Chamado pelo poder da Possessão no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_fantasma_possession")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (CHANNELING.containsKey(player.getUUID())) {
            return;
        }
        if (!SpectralForm.isSpectral(player)) {
            player.displayClientMessage(Component.literal("Você só pode possuir um corpo na forma espectral"), true);
            return;
        }
        Mob target = raycast(player);
        if (target == null) {
            return;
        }
        CHANNELING.put(player.getUUID(), new Channel(target));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.VEX_CHARGE, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    @Nullable
    private static Mob raycast(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(RANGE));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }

        AABB area = player.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, area,
                entity -> entity instanceof Mob && entity instanceof Enemy && entity.isAlive() && entity.isPickable(),
                eye.distanceToSqr(end));
        return hit == null ? null : (Mob) hit.getEntity();
    }

    private static DamageSource possession(ServerPlayer player) {
        return new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(POSSESSION), player);
    }

    // === Canalização ===

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // Cópia das chaves: o golpe no fim da canalização tira o jogador do mapa no meio do laço
        for (UUID uuid : List.copyOf(CHANNELING.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            Channel channel = CHANNELING.get(uuid);
            if (player == null || !canKeepChanneling(player, channel.target)) {
                CHANNELING.remove(uuid);
                continue;
            }
            channel.ticks++;
            channelParticles(player, channel);
            if (channel.ticks >= CHANNEL_TICKS) {
                CHANNELING.remove(uuid);
                strike(player, channel.target);
            }
        }

        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (!SpectralForm.isFantasma(player) || !SpectralForm.isPossessing(player) || player.isDeadOrDying()) {
                continue;
            }
            int left = player.getData(FantasmaRegistry.POSSESSION_TICKS_LEFT) - 1;
            if (left <= 0) {
                explode(player);
            } else {
                player.setData(FantasmaRegistry.POSSESSION_TICKS_LEFT, left);
            }
        }
    }

    private static boolean canKeepChanneling(ServerPlayer player, Mob target) {
        return !player.isDeadOrDying() && SpectralForm.isSpectral(player)
                && target.isAlive() && target.level() == player.level()
                && target.distanceToSqr(player) <= CHANNEL_KEEP_RANGE * CHANNEL_KEEP_RANGE;
    }

    // Almas saindo do peito do Fantasma e indo até o mob; a cada tick elas chegam um pouco mais perto dele
    private static void channelParticles(ServerPlayer player, Channel channel) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        Mob target = channel.target;
        Vec3 from = player.position().add(0, player.getBbHeight() * 0.6, 0);
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
        float reach = Math.min(1, channel.ticks / (float) CHANNEL_TICKS);
        for (int i = 0; i < 3; i++) {
            Vec3 point = from.lerp(to, random.nextFloat() * reach);
            level.sendParticles(ParticleTypes.SOUL, point.x, point.y, point.z, 1, 0.05, 0.05, 0.05, 0.01);
        }
    }

    private static void strike(ServerPlayer player, Mob target) {
        capturing = target;
        capturedItems.clear();
        capturedExperience = 0;
        boolean killed;
        try {
            killed = target.hurt(possession(player), DAMAGE) && target.isDeadOrDying();
        } finally {
            capturing = null;
        }
        if (killed) {
            possess(player, target, new PossessedRemains(List.copyOf(capturedItems), capturedExperience));
        }
        capturedItems.clear();
    }

    // LOWEST: entra o que outros mods já tiraram ou acrescentaram aos drops
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity() == capturing) {
            for (ItemEntity drop : event.getDrops()) {
                capturedItems.add(drop.getItem().copy());
            }
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        if (event.getEntity() == capturing) {
            capturedExperience += event.getDroppedExperience();
            event.setCanceled(true);
        }
    }

    // === O corpo possuído ===

    private static void possess(ServerPlayer player, Mob body, PossessedRemains remains) {
        ServerLevel level = player.serverLevel();
        double x = body.getX();
        double y = body.getY();
        double z = body.getZ();
        float yaw = body.getYHeadRot();
        float pitch = body.getXRot();

        // O corpo some na hora: quem está em volta vê o Fantasma no lugar dele, e não o mob caindo morto
        body.discard();
        // A queda que ele vinha acumulando como fantasma não pode cair no corpo novo
        player.resetFallDistance();
        player.teleportTo(level, x, y, z, yaw, pitch);
        setPossessed(player, true);
        player.setData(FantasmaRegistry.POSSESSION_TICKS_LEFT, DURATION_TICKS);
        player.setData(FantasmaRegistry.POSSESSED_REMAINS, remains);
        syncClock(player);

        level.sendParticles(ParticleTypes.SCULK_SOUL, x, y + 1.0, z, 25, 0.3, 0.6, 0.3, 0.05);
        level.playSound(null, x, y, z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    private static void setPossessed(ServerPlayer player, boolean possessed) {
        AttributeInstance instance = player.getAttribute(FantasmaRegistry.POSSESSED);
        if (instance != null) {
            instance.setBaseValue(possessed ? 1.0 : 0.0);
        }
        if (!possessed) {
            player.removeData(FantasmaRegistry.POSSESSION_TICKS_LEFT);
            player.removeData(FantasmaRegistry.POSSESSED_REMAINS);
        }
    }

    // O tempo acabou: o corpo estoura (só o efeito, sem dano e sem quebrar blocos), o mob morre de verdade (os drops
    // dele caem ali) e o Fantasma volta à forma espectral
    private static void explode(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        dropRemains(player, level, player.position());
        setPossessed(player, false);
        syncClock(player);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 1.0, player.getZ(),
                1, 0, 0, 0, 0);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 4.0f, 0.7f);
        SpectralForm.forgetTargets(player);
    }

    private static void dropRemains(ServerPlayer player, ServerLevel level, Vec3 at) {
        if (!player.hasData(FantasmaRegistry.POSSESSED_REMAINS)) {
            return;
        }
        PossessedRemains remains = player.getData(FantasmaRegistry.POSSESSED_REMAINS);
        for (ItemStack stack : remains.items()) {
            ItemEntity drop = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack.copy());
            drop.setDefaultPickUpDelay();
            level.addFreshEntity(drop);
        }
        if (remains.experience() > 0) {
            ExperienceOrb.award(level, at, remains.experience());
        }
    }

    private static void syncClock(ServerPlayer player) {
        long end = SpectralForm.isPossessing(player)
                ? player.level().getGameTime() + player.getData(FantasmaRegistry.POSSESSION_TICKS_LEFT)
                : 0;
        PossessionClockPayload.send(player, end);
    }

    // Ao entrar de novo no servidor, o relógio volta a mostrar o tempo que ainda falta
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncClock(player);
        }
    }

    // Morrer acaba com a possessão: o mob morre junto (os drops caem onde o Fantasma morreu), e o valor base do
    // atributo, que passaria para o jogador renascido, volta a 0
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player
                && event.getOriginal() instanceof ServerPlayer original) {
            dropRemains(original, original.serverLevel(), original.position());
            setPossessed(player, false);
            syncClock(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHANNELING.clear();
    }
}
