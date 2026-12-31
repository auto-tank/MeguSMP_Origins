package com.drigohhh.megusmporigins.sculkdemon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.efeitos.EfeitosRegistry;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Velho Selo: a até 16 blocos de sculk o Sculk Demon se regenera de graça, meio coração a cada 2s; com almas
// guardadas no Coração, no ritmo de uma Regeneração V, gastando 1 alma por meio coração curado.
// A até 16 blocos de ametista, o material da antiga Prisão, o selo desperta: ele fica surdo (a Audição Aguçada
// para de destacar), com Lentidão III e Corta-Cura, que também anula a cura do sculk.
// Levar um golpe de fragmento de ametista aplica Corta-Cura por 10s.
// Os blocos e itens vêm das tags megusmp_origins:sculk_heal_blocks, megusmp_origins:amethyst_blocks e megusmp_origins:amethyst_weapons.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class OldSeal {
    private static final int RANGE = 16;
    // ArchWarden: a ressonância com o sculk alcança 24 blocos e a cura base é de 1 coração a cada 2s (a ametista continua
    // a 16 blocos, e a cura com almas continua a mesma)
    private static final int ARCHWARDEN_SCULK_RANGE = 24;
    private static final float ARCHWARDEN_BASE_HEAL = 2.0f;
    private static final int CHECK_INTERVAL = 20;
    // Duram um pouco mais que o intervalo para não piscarem; somem até 2s depois de se afastar da ametista
    private static final int SEAL_EFFECT_TICKS = 40;
    private static final int SEAL_SLOWNESS_AMPLIFIER = 2;
    private static final int AMETHYST_HIT_HEAL_CUT_TICKS = 20 * 10;
    // Cura perto de sculk em pulsos de 1 de vida (meio coração), como o efeito Regeneração (50 >> nível ticks):
    // - de graça, sem mexer na barra de chamas: 1 pulso a cada 40 ticks (0,5/s);
    // - com almas guardadas: o ritmo da Regeneração V (a da maçã encantada antiga: 50 >> 4 = a cada 3 ticks,
    //   ~6,7/s), gastando 1 alma por pulso (4 de exaustão, que o Coração Corrompido tira das almas guardadas).
    private static final float HEAL_PER_PULSE = 1.0f;
    private static final int BASE_HEAL_INTERVAL = 40;
    private static final int SOUL_REGEN_AMPLIFIER = 4;
    private static final int SOUL_HEAL_INTERVAL = 50 >> SOUL_REGEN_AMPLIFIER;
    private static final float EXHAUSTION_PER_SOUL = 4.0f;
    // Textos fixos em português, iguais em qualquer idioma do jogo
    private static final Component HEALING_MESSAGE =
            Component.literal("Ressonar com o Sculk próximo está curando seus ferimentos...").withStyle(ChatFormatting.AQUA);
    private static final Component SEALED_MESSAGE =
            Component.literal("A Ametista restringe seus poderes...").withStyle(ChatFormatting.LIGHT_PURPLE);

    // Sculk Demons que estão perto de ametista / de sculk na última checagem (só no servidor)
    private static final Set<UUID> SEALED = new HashSet<>();
    private static final Set<UUID> NEAR_SCULK = new HashSet<>();
    // Até quando (tempo de jogo) vai o Corta-Cura de um golpe de ametista: só ele troca o aviso de cura pelo roxo,
    // um Corta-Cura de outra origem (Sifão Rúbeo do Vampiro) não
    private static final Map<UUID, Long> AMETHYST_HIT_UNTIL = new HashMap<>();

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
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        if (!hasOldSeal(player) || player.isSpectator()) {
            SEALED.remove(id);
            NEAR_SCULK.remove(id);
            AMETHYST_HIT_UNTIL.remove(id);
            return;
        }

        // A varredura de blocos é a parte cara: 1 vez por segundo. Os pulsos de cura usam o resultado dela.
        if (player.tickCount % CHECK_INTERVAL == 0) {
            Proximity near = scan(player.serverLevel(), player.blockPosition(),
                    CorruptedHeart.isArchWarden(player) ? ARCHWARDEN_SCULK_RANGE : RANGE);
            if (near.amethyst()) {
                SEALED.add(id);
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SEAL_EFFECT_TICKS,
                        SEAL_SLOWNESS_AMPLIFIER, false, false, true));
                player.addEffect(new MobEffectInstance(EfeitosRegistry.HEAL_CUT, SEAL_EFFECT_TICKS, 0, false, false, true));
            } else {
                SEALED.remove(id);
            }
            if (near.sculk()) {
                NEAR_SCULK.add(id);
                // Na action bar, como o aviso do Riftwalk, enquanto haveria cura: a ametista (por perto ou o golpe
                // de uma) troca o aviso de cura pelo de restrição, porque o Corta-Cura dela está anulando a cura
                // Submersa, a action bar mostra a contagem da Assombração Subterrânea no lugar destes avisos
                if (player.getHealth() < player.getMaxHealth() && !SubterraneanHaunt.isBurrowed(player)) {
                    if (near.amethyst() || isAmethystHitActive(player)) {
                        player.displayClientMessage(SEALED_MESSAGE, true);
                    } else if (!player.hasEffect(EfeitosRegistry.HEAL_CUT)) {
                        player.displayClientMessage(HEALING_MESSAGE, true);
                    }
                }
            } else {
                NEAR_SCULK.remove(id);
            }
        }

        if (NEAR_SCULK.contains(id) && player.getHealth() < player.getMaxHealth()) {
            healPulse(player);
        }
    }

    private static void healPulse(ServerPlayer player) {
        boolean soulPowered = CorruptedHeart.getSouls(player) > 0;
        if (player.tickCount % (soulPowered ? SOUL_HEAL_INTERVAL : BASE_HEAL_INTERVAL) != 0) {
            return;
        }
        float before = player.getHealth();
        // Passa pelo heal() normal: o Corta-Cura (da ametista ou de um golpe) cancela, e aí nada é gasto
        player.heal(!soulPowered && CorruptedHeart.isArchWarden(player) ? ARCHWARDEN_BASE_HEAL : HEAL_PER_PULSE);
        float healed = player.getHealth() - before;
        if (healed <= 0) {
            return;
        }
        if (soulPowered) {
            // Gasto proporcional ao que curou de fato (1 alma por meio coração): perto da vida cheia o pulso cura
            // menos e cobra menos. A fração fica na exaustão até completar uma alma, como a fome vanilla.
            // Só pulsa com pelo menos 1 alma guardada, então nada vaza para a barra de chamas.
            player.causeFoodExhaustion(healed / HEAL_PER_PULSE * EXHAUSTION_PER_SOUL);
        }
        player.serverLevel().sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 1.0,
                player.getZ(), soulPowered ? 2 : 1, 0.3, 0.4, 0.3, 0.02);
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
            AMETHYST_HIT_UNTIL.put(player.getUUID(), player.level().getGameTime() + AMETHYST_HIT_HEAL_CUT_TICKS);
            player.displayClientMessage(SEALED_MESSAGE, true);
        }
    }

    // O Corta-Cura do golpe ainda vale (e não foi tirado por leite ou outra coisa)
    private static boolean isAmethystHitActive(ServerPlayer player) {
        Long until = AMETHYST_HIT_UNTIL.get(player.getUUID());
        if (until == null) {
            return false;
        }
        if (player.level().getGameTime() >= until || !player.hasEffect(EfeitosRegistry.HEAL_CUT)) {
            AMETHYST_HIT_UNTIL.remove(player.getUUID());
            return false;
        }
        return true;
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SEALED.remove(event.getEntity().getUUID());
        NEAR_SCULK.remove(event.getEntity().getUUID());
        AMETHYST_HIT_UNTIL.remove(event.getEntity().getUUID());
    }

    // Procura blocos de sculk e de ametista numa esfera de 16 blocos. Pula as seções de chunk (16x16x16) cuja paleta
    // nem contém esses blocos, então quase sempre pouca coisa é olhada bloco a bloco. Chunks não carregados contam
    // como vazios.
    private static Proximity scan(ServerLevel level, BlockPos center, int sculkRange) {
        boolean sculk = false;
        boolean amethyst = false;
        int range = Math.max(sculkRange, RANGE);
        int sculkRangeSqr = sculkRange * sculkRange;
        int amethystRangeSqr = RANGE * RANGE;
        int rangeSqr = range * range;
        int minX = center.getX() - range;
        int maxX = center.getX() + range;
        int minY = center.getY() - range;
        int maxY = center.getY() + range;
        int minZ = center.getZ() - range;
        int maxZ = center.getZ() + range;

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
                                int distanceSqr = dx * dx + dy * dy + dz * dz;
                                if (distanceSqr > rangeSqr) {
                                    continue;
                                }
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (lookSculk && distanceSqr <= sculkRangeSqr && state.is(SculkDemonRegistry.SCULK_HEAL_BLOCKS)) {
                                    sculk = true;
                                    lookSculk = false;
                                }
                                if (lookAmethyst && distanceSqr <= amethystRangeSqr
                                        && state.is(SculkDemonRegistry.AMETHYST_BLOCKS)) {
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
