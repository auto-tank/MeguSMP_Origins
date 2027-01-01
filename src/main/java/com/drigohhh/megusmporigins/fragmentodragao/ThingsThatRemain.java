package com.drigohhh.megusmporigins.fragmentodragao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

// Coisas que Continuam Aqui (passiva do Fragmento de Dragão): ferido, depois de CHARGE_TICKS (5s) seguidos a até RADIUS
// blocos de alguma flor ou criatura, o Fragmento rouba a vida delas:
// - até MAX_CREATURES criaturas ou jogadores (os mais perto) perdem 1 coração cada, atravessando a armadura, e ele ganha
//   o que elas perderam (até 1 coração de cada). Aliados (FTB Teams) e quem você não pode ferir ficam de fora;
// - até MAX_FLOWERS flores (as mais perto) murcham, e cada uma dá 1 coração: a flor plantada vira um arbusto seco (num
//   vaso, um vaso com arbusto seco) e, onde o arbusto seco não para em pé, ela cai no chão como item. A rosa do Wither
//   já está murcha e não conta. Flores em terreno protegido (FTB Chunks e afins, pelo evento de quebrar bloco) também
//   não.
// Sofrer dano zera a contagem dos 5s (e afastar-se de tudo também). Depois de roubar, a passiva entra em recarga de
// COOLDOWN_TICKS. Com a vida cheia ela nem conta, para não matar flores à toa. O relógio da papoula acima da fome
// mostra os 5s e depois a recarga (SkillClock.THINGS_THAT_REMAIN).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ThingsThatRemain {
    private static final double RADIUS = 10.0;
    public static final int CHARGE_TICKS = 5 * 20;
    private static final int COOLDOWN_TICKS = 60 * 20;
    private static final int MAX_CREATURES = 5;
    private static final int MAX_FLOWERS = 5;
    private static final float HEART = 2.0f;
    // Procurar as flores em volta é mais caro: a procura de "tem algo vivo por perto?" roda a cada SCAN_INTERVAL
    private static final int SCAN_INTERVAL = 10;
    private static final double EPSILON = 1.0E-3;

    private static final DustParticleOptions LIFE_DUST = new DustParticleOptions(new Vector3f(0.62f, 0.27f, 0.95f), 0.9f);
    private static final DustParticleOptions PETAL_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.62f, 0.78f), 0.9f);

    // Só no servidor: desde quando (gameTime) cada Fragmento ferido está perto de algo vivo
    private static final Map<UUID, Long> NEAR_SINCE = new HashMap<>();

    private ThingsThatRemain() {}

    // ===== A contagem =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean origin = DragonFragment.isFragment(player);
        long now = player.level().getGameTime();
        long used = player.getData(FragmentoDragaoRegistry.SIPHON_USED);
        boolean cooling = used != 0L && now < used + COOLDOWN_TICKS;
        boolean hurt = player.getHealth() < player.getMaxHealth() - EPSILON;
        UUID id = player.getUUID();
        if (!origin || cooling || !hurt || !player.isAlive() || player.isSpectator()) {
            NEAR_SINCE.remove(id);
        } else if ((now + player.getId()) % SCAN_INTERVAL == 0) {
            if (anyCreature(player) || anyFlower(player)) {
                NEAR_SINCE.putIfAbsent(id, now);
            } else {
                NEAR_SINCE.remove(id);
            }
        }
        Long since = NEAR_SINCE.get(id);
        if (since != null && now - since >= CHARGE_TICKS) {
            NEAR_SINCE.remove(id);
            since = null;
            if (siphon(player)) {
                used = now;
                player.setData(FragmentoDragaoRegistry.SIPHON_USED, now);
            }
        }
        SkillClocks.sync(player, SkillClock.THINGS_THAT_REMAIN, origin,
                since == null ? 0L : since + CHARGE_TICKS, CHARGE_TICKS, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }

    // Sofrer dano (de verdade, depois de armadura e afins) zera a contagem
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 0.0f) {
            NEAR_SINCE.remove(player.getUUID());
        }
    }

    // ===== Quem perde a vida =====

    private static boolean anyCreature(ServerPlayer player) {
        return !player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS),
                target -> canDrain(player, target)).isEmpty();
    }

    private static List<LivingEntity> creatures(ServerPlayer player) {
        List<LivingEntity> found = new ArrayList<>(player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(RADIUS), target -> canDrain(player, target)));
        found.sort(Comparator.comparingDouble(player::distanceToSqr));
        return found.size() > MAX_CREATURES ? found.subList(0, MAX_CREATURES) : found;
    }

    private static boolean canDrain(ServerPlayer player, LivingEntity target) {
        return MediadorAllies.isHarmableFoe(player, target) && target.distanceToSqr(player) <= RADIUS * RADIUS;
    }

    private static boolean anyFlower(ServerPlayer player) {
        return !flowers(player, 1, true).isEmpty();
    }

    // As flores mais perto, até "max", numa esfera de RADIUS blocos em volta dos pés (firstOnly: para na primeira achada)
    private static List<BlockPos> flowers(ServerPlayer player, int max, boolean firstOnly) {
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();
        int r = (int) Math.ceil(RADIUS);
        List<BlockPos> found = new ArrayList<>();
        if (!level.isAreaLoaded(center, r)) {
            return found;
        }
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (pos.distSqr(center) <= RADIUS * RADIUS && isFlower(level.getBlockState(pos))) {
                found.add(pos.immutable());
                if (firstOnly) {
                    return found;
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
        return found.size() > max ? found.subList(0, max) : found;
    }

    // Flores plantadas (das altas, só a metade de baixo) e flores em vasos; a rosa do Wither já está murcha
    private static boolean isFlower(BlockState state) {
        if (state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POTTED_WITHER_ROSE)) {
            return false;
        }
        if (state.is(BlockTags.SMALL_FLOWERS)) {
            return true;
        }
        if (state.is(BlockTags.TALL_FLOWERS)) {
            return !state.hasProperty(DoublePlantBlock.HALF) || state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER;
        }
        return state.getBlock() instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR
                && pot.getPotted().defaultBlockState().is(BlockTags.SMALL_FLOWERS);
    }

    // ===== O roubo =====

    // Devolve false se, na hora, não havia mais nada para roubar (a recarga não começa)
    private static boolean siphon(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        float gained = 0.0f;
        int drained = 0;
        Vec3 chest = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
        DamageSource source = DragonFragment.damage(level, FragmentoDragaoRegistry.DRAGON_SIPHON, player, player);
        for (LivingEntity target : creatures(player)) {
            float before = target.getHealth() + target.getAbsorptionAmount();
            // O roubo não dá ao alvo o tempo de invulnerabilidade de um golpe, nem é barrado por ele
            int invulnerable = target.invulnerableTime;
            target.invulnerableTime = 0;
            target.hurt(source, HEART);
            target.invulnerableTime = invulnerable;
            float after = target.isAlive() ? target.getHealth() + target.getAbsorptionAmount() : 0.0f;
            float lost = Math.min(HEART, Math.max(0.0f, before - after));
            if (lost > EPSILON) {
                gained += lost;
                drained++;
                trail(level, target.position().add(0.0, target.getBbHeight() * 0.6, 0.0), chest, LIFE_DUST);
            }
        }
        for (BlockPos pos : flowers(player, MAX_FLOWERS, false)) {
            if (wither(level, player, pos)) {
                gained += HEART;
                drained++;
                trail(level, Vec3.atCenterOf(pos), chest, PETAL_DUST);
            }
        }
        if (drained == 0) {
            return false;
        }
        player.heal(gained);
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, player.getX(), player.getEyeY() + 0.3, player.getZ(), 8,
                0.4, 0.2, 0.4, 0.0);
        level.sendParticles(ParticleTypes.HEART, player.getX(), player.getY(1.0) + 0.4, player.getZ(),
                Math.max(1, Math.round(gained / HEART)), 0.4, 0.2, 0.4, 0.0);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, 1.0f, 1.2f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.0f, 0.8f);
        player.displayClientMessage(Component.literal("Coisas que Continuam Aqui: +" + formatHearts(gained))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return true;
    }

    // A flor murcha: vira um arbusto seco (num vaso, o vaso com arbusto seco) ou, onde ele não para em pé, cai como item.
    // Terreno protegido barra (o mesmo evento de quebrar bloco que um jogador dispararia).
    private static boolean wither(ServerLevel level, ServerPlayer player, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!isFlower(state)) {
            return false;
        }
        BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(level, pos, state, player);
        if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
            return false;
        }
        // As partículas e o som de quebrar a flor
        level.levelEvent(2001, pos, Block.getId(state));
        if (state.getBlock() instanceof FlowerPotBlock) {
            level.setBlock(pos, Blocks.POTTED_DEAD_BUSH.defaultBlockState(), Block.UPDATE_ALL);
        } else if (Blocks.DEAD_BUSH.defaultBlockState().canSurvive(level, pos)) {
            // Numa flor alta, a metade de cima some sozinha (sem item) quando a de baixo vira o arbusto
            level.setBlock(pos, Blocks.DEAD_BUSH.defaultBlockState(), Block.UPDATE_ALL);
        } else {
            level.destroyBlock(pos, true, player);
        }
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4,
                0.2, 0.2, 0.2, 0.01);
        return true;
    }

    // A vida correndo do alvo até o peito do Fragmento
    private static void trail(ServerLevel level, Vec3 from, Vec3 to, ParticleOptions particle) {
        int points = Math.max(4, (int) Math.ceil(from.distanceTo(to) * 1.5));
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i <= points; i++) {
            Vec3 point = from.lerp(to, (double) i / points);
            batch.add(particle, point.x, point.y, point.z, 1, 0.04, 0.04, 0.04, 0.0);
        }
        batch.send();
    }

    private static String formatHearts(float health) {
        float hearts = health / HEART;
        String number = hearts == Math.floor(hearts) ? String.valueOf((int) hearts)
                : String.format("%.1f", hearts).replace('.', ',');
        return number + (hearts == 1.0f ? " coração" : " corações");
    }

    // ===== Saídas =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        NEAR_SINCE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        NEAR_SINCE.clear();
    }
}
