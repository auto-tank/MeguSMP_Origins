package com.drigohhh.drismp.sculkdemon;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.efeitos.EfeitosRegistry;
import com.drigohhh.drismp.registry.sculkdemon.SculkDemonRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// Velho Selo: a até 16 blocos de sculk o Sculk Demon se regenera gastando a barra de chamas, como a regeneração
// vanilla gasta saturação/fome; com almas guardadas no Coração, 3x mais rápido gastando o dobro.
// A até 16 blocos de ametista, o material da antiga Prisão, o selo desperta: ele fica surdo (a Audição Aguçada
// para de destacar), com Lentidão III e Corta-Cura, que também anula a cura do sculk.
// Levar um golpe de fragmento de ametista aplica Corta-Cura por 10s.
// Os blocos e itens vêm das tags drismp:sculk_heal_blocks, drismp:amethyst_blocks e drismp:amethyst_weapons.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class OldSeal {
    private static final int RANGE = 16;
    private static final int CHECK_INTERVAL = 20;
    // Duram um pouco mais que o intervalo para não piscarem; somem até 2s depois de se afastar da ametista
    private static final int SEAL_EFFECT_TICKS = 40;
    private static final int SEAL_SLOWNESS_AMPLIFIER = 2;
    private static final int AMETHYST_HIT_HEAL_CUT_TICKS = 20 * 10;
    // Cura por segundo perto de sculk, paga como a regeneração vanilla paga com saturação/fome:
    // - só com a barra de chamas: 0,5/s (1x), a 6 de exaustão por ponto de vida (custo vanilla) = 3/s (1x);
    // - com almas guardadas: 1,5/s (3x), a 4 de exaustão por ponto de vida = 6/s (2x);
    // - sem almas e com a barra vazia: não cura.
    // A exaustão sai primeiro das almas guardadas (Coração Corrompido) e depois da barra de chamas.
    private static final float BASE_HEAL = 0.5f;
    private static final float SOUL_HEAL = BASE_HEAL * 3;
    private static final float EXHAUSTION_PER_HEALTH = 6.0f;
    private static final float SOUL_EXHAUSTION_PER_HEALTH = 4.0f;

    // Sculk Demons que estão perto de ametista agora (só no servidor)
    private static final Set<UUID> SEALED = new HashSet<>();

    private OldSeal() {}

    private record Proximity(boolean sculk, boolean amethyst) {}

    public static boolean hasOldSeal(Player player) {
        return player.getAttributeValue(SculkDemonRegistry.OLD_SEAL) > 0;
    }

    // Usado pela Audição Aguçada: perto de ametista o Sculk Demon não ouve nada
    public static boolean isSealed(Player player) {
        return SEALED.contains(player.getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL != 0) {
            return;
        }
        if (!hasOldSeal(player) || player.isSpectator()) {
            SEALED.remove(player.getUUID());
            return;
        }

        Proximity near = scan(player.serverLevel(), player.blockPosition());
        if (near.amethyst()) {
            SEALED.add(player.getUUID());
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SEAL_EFFECT_TICKS,
                    SEAL_SLOWNESS_AMPLIFIER, false, false, true));
            player.addEffect(new MobEffectInstance(EfeitosRegistry.HEAL_CUT, SEAL_EFFECT_TICKS, 0, false, false, true));
        } else {
            SEALED.remove(player.getUUID());
        }

        boolean hasSouls = CorruptedHeart.getSouls(player) > 0;
        boolean hasFuel = hasSouls || player.getFoodData().getFoodLevel() > 0;
        if (near.sculk() && hasFuel && player.getHealth() < player.getMaxHealth()) {
            float before = player.getHealth();
            // Passa pelo heal() normal: o Corta-Cura (da ametista ou de um golpe) cancela, e aí nada é gasto
            player.heal(hasSouls ? SOUL_HEAL : BASE_HEAL);
            float healed = player.getHealth() - before;
            if (healed > 0) {
                player.causeFoodExhaustion(healed * (hasSouls ? SOUL_EXHAUSTION_PER_HEALTH : EXHAUSTION_PER_HEALTH));
                player.serverLevel().sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 1.0,
                        player.getZ(), hasSouls ? 4 : 2, 0.3, 0.4, 0.3, 0.02);
            }
        }
    }

    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !hasOldSeal(player)) {
            return;
        }
        // Só golpe corpo a corpo: quem bate é o próprio atacante, com um item de ametista na mão
        DamageSource source = event.getSource();
        if (source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker
                && attacker.getMainHandItem().is(SculkDemonRegistry.AMETHYST_WEAPONS)) {
            player.addEffect(new MobEffectInstance(EfeitosRegistry.HEAL_CUT, AMETHYST_HIT_HEAL_CUT_TICKS), attacker);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SEALED.remove(event.getEntity().getUUID());
    }

    // Procura blocos de sculk e de ametista numa esfera de 16 blocos. Pula as seções de chunk (16x16x16) cuja paleta
    // nem contém esses blocos, então quase sempre pouca coisa é olhada bloco a bloco. Chunks não carregados contam
    // como vazios.
    private static Proximity scan(ServerLevel level, BlockPos center) {
        boolean sculk = false;
        boolean amethyst = false;
        int rangeSqr = RANGE * RANGE;
        int minX = center.getX() - RANGE;
        int maxX = center.getX() + RANGE;
        int minY = center.getY() - RANGE;
        int maxY = center.getY() + RANGE;
        int minZ = center.getZ() - RANGE;
        int maxZ = center.getZ() + RANGE;

        for (int sx = minX >> 4; sx <= maxX >> 4; sx++) {
            for (int sz = minZ >> 4; sz <= maxZ >> 4; sz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
                if (chunk == null) {
                    continue;
                }
                int fromSection = Math.max(minY >> 4, chunk.getMinSection());
                int toSection = Math.min(maxY >> 4, chunk.getMaxSection() - 1);
                for (int sy = fromSection; sy <= toSection; sy++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir()) {
                        continue;
                    }
                    boolean lookSculk = !sculk && section.maybeHas(state -> state.is(SculkDemonRegistry.SCULK_HEAL_BLOCKS));
                    boolean lookAmethyst = !amethyst && section.maybeHas(state -> state.is(SculkDemonRegistry.AMETHYST_BLOCKS));
                    if (!lookSculk && !lookAmethyst) {
                        continue;
                    }

                    blocks:
                    for (int x = Math.max(minX, sx << 4); x <= Math.min(maxX, (sx << 4) + 15); x++) {
                        for (int y = Math.max(minY, sy << 4); y <= Math.min(maxY, (sy << 4) + 15); y++) {
                            for (int z = Math.max(minZ, sz << 4); z <= Math.min(maxZ, (sz << 4) + 15); z++) {
                                int dx = x - center.getX();
                                int dy = y - center.getY();
                                int dz = z - center.getZ();
                                if (dx * dx + dy * dy + dz * dz > rangeSqr) {
                                    continue;
                                }
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (lookSculk && state.is(SculkDemonRegistry.SCULK_HEAL_BLOCKS)) {
                                    sculk = true;
                                    lookSculk = false;
                                }
                                if (lookAmethyst && state.is(SculkDemonRegistry.AMETHYST_BLOCKS)) {
                                    amethyst = true;
                                    lookAmethyst = false;
                                }
                                if (!lookSculk && !lookAmethyst) {
                                    break blocks;
                                }
                            }
                        }
                    }
                    if (sculk && amethyst) {
                        return new Proximity(true, true);
                    }
                }
            }
        }
        return new Proximity(sculk, amethyst);
    }
}
