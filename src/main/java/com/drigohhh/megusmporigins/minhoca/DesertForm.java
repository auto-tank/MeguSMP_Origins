package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.sculkdemon.SubterraneanHaunt;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.Map;
import java.util.UUID;

// A forma Deserta: escava.
// - O Instinto (um toque) a faz mergulhar no chão: ela passa por dentro da terra, da areia, da pedra e do resto que o mundo
//   gera (a tag DIGGABLE) sem tirar nenhum bloco do lugar, deitada (cabe em vãos de 1 bloco), para onde olha; espaço sobe e
//   agachar desce. O que alguém construiu (tábuas, tijolos, pedregulho, obsidiana) e a rocha-mãe a param.
//   Saiu da terra (na superfície ou numa caverna), volta a andar normal. Não há limite de tempo.
// - Quem move é o cliente (client/WormMotion). Aqui, o servidor deixa o corpo dela passar pelos blocos (noPhysics, que o
//   jogo apaga todo tick e por isso é religado no fim de cada um), tira o dano de sufocar, guarda o último lugar bom e a
//   devolve a ele se ela parar dentro de algo que não se escava.
// - Embaixo da terra os mobs a esquecem e ela não bate em ninguém. Quem está por perto ouve a escavação: até 16 blocos, 10
//   no nível 10, e 32 no nível 20; a partir do nível 15 o som não diz mais de que lado vem. No nível 5 o nome dela some.
// - Em combate com jogadores, sair do chão tranca a escavação por 1 min.
// - Na superfície anda 25% mais devagar.
// - Segurando o Instinto, sente as estruturas por perto (StructureSense). Os minérios ficam em DesertTouch.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DesertForm {
    private static final ResourceLocation SPEED_ID = MeguSMPOrigins.id("worm_desert_speed");
    private static final ResourceLocation BURROW_ID = MeguSMPOrigins.id("worm_burrowed");
    private static final double SURFACE_SLOW = -0.25;
    // Em blocos por tick: 4 blocos/s, 5 no nível 15 e 6 no nível 20
    private static final double DIG_SPEED = 0.2;
    private static final int COMBAT_COOLDOWN_TICKS = 60 * 20;
    // O tempo para o corpo entrar na terra antes de "fora da terra" contar como ter saído
    public static final int ENTER_TICKS = 15;
    private static final int OUT_TICKS = 4;
    private static final int STUCK_TICKS = 10;
    private static final int SOUND_TICKS = 7;

    static final Cooldowns DIG_COOLDOWN = new Cooldowns();

    private static final class Dig {
        int ticks;
        int out;
        int stuck;
        Vec3 good;
        Vec3 last;
    }

    private static final Map<UUID, Dig> DIGGING = PlayerMemory.untilLogout();

    private DesertForm() {}

    // ===== Nos dois lados =====

    public static double digSpeed(Player player) {
        int stage = WormStage.of(player);
        return DIG_SPEED * (stage >= 4 ? 1.5 : stage >= 3 ? 1.25 : 1.0);
    }

    public static boolean isSolid(Level level, BlockPos pos, BlockState state) {
        return !state.isAir() && !state.getCollisionShape(level, pos).isEmpty();
    }

    // Algum bloco dentro da caixa que ela escava (diggable) ou que a para (!diggable)
    public static boolean touches(Level level, AABB box, boolean diggable) {
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (isSolid(level, pos, state) && state.is(MinhocaRegistry.DIGGABLE) == diggable
                    && state.getCollisionShape(level, pos).toAabbs().stream().anyMatch(part -> part.move(pos).intersects(box))) {
                return true;
            }
        }
        return false;
    }

    // Um tiquinho menor que o corpo: encostar num bloco não é estar dentro dele
    public static AABB body(Entity entity) {
        return entity.getBoundingBox().deflate(0.02);
    }

    // ===== Mergulhar e sair =====

    static void dig(ServerPlayer player) {
        if (CosmicWorm.isBurrowed(player)) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.dig_exit")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long left = DIG_COOLDOWN.remaining(player);
        if (left > 0) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.dig_cooldown", (left + 19) / 20)
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        BlockState ground = player.level().getBlockState(player.getOnPos());
        if (player.isPassenger() || !player.onGround() || !ground.is(MinhocaRegistry.DIGGABLE)) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.dig_ground")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        submerge(player);
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), ground.getSoundType().getBreakSound(),
                SoundSource.PLAYERS, 1.0f, 0.6f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), player.getX(), player.getY() + 0.1,
                player.getZ(), 50, 0.4, 0.1, 0.4, 0.2);
        SubterraneanHaunt.dropAggro(level, player);
    }

    private static void submerge(ServerPlayer player) {
        Dig dig = new Dig();
        dig.good = player.position();
        dig.last = dig.good;
        DIGGING.put(player.getUUID(), dig);
        Modifiers.set(player, MinhocaRegistry.WORM_BURROWED, BURROW_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
        player.noPhysics = true;
    }

    private static void emerge(ServerPlayer player) {
        DIGGING.remove(player.getUUID());
        Modifiers.remove(player, MinhocaRegistry.WORM_BURROWED, BURROW_ID);
        player.noPhysics = false;
        player.resetFallDistance();
        if (InCombat.isInCombatWithPlayer(player)) {
            DIG_COOLDOWN.start(player, COMBAT_COOLDOWN_TICKS);
        }
    }

    static void tick(ServerPlayer player, int stage, long now) {
        Modifiers.set(player, Attributes.MOVEMENT_SPEED, SPEED_ID, SURFACE_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Dig dig = DIGGING.get(player.getUUID());
        if (dig == null) {
            // Saiu do jogo debaixo da terra: volta debaixo dela, em vez de sufocar
            if (player.tickCount < 40 && touches(player.level(), body(player), true)) {
                submerge(player);
            }
            CosmicWorm.setNameless(player, false);
            return;
        }
        player.noPhysics = true;
        player.resetFallDistance();
        dig.ticks++;
        CosmicWorm.setNameless(player, stage >= 1);
        AABB body = body(player);
        boolean inside = touches(player.level(), body, true);
        boolean trapped = touches(player.level(), body, false);
        if (trapped) {
            // Dentro de algo que não se escava (um bloco posto em cima dela, um cliente que não obedeceu)
            if (++dig.stuck >= STUCK_TICKS) {
                dig.stuck = 0;
                player.connection.teleport(dig.good.x, dig.good.y, dig.good.z, player.getYRot(), player.getXRot());
            }
        } else {
            dig.stuck = 0;
            dig.good = player.position();
        }
        dig.out = inside || trapped ? 0 : dig.out + 1;
        if (player.isPassenger() || dig.ticks > ENTER_TICKS && dig.out >= OUT_TICKS) {
            emerge(player);
            return;
        }
        if (dig.ticks % 20 == 0) {
            SubterraneanHaunt.dropAggro(player.serverLevel(), player);
        }
        if (dig.ticks % SOUND_TICKS == 0) {
            if (player.position().distanceToSqr(dig.last) > 0.04) {
                rumble(player, stage);
            }
            dig.last = player.position();
        }
    }

    // O som da escavação, para cada um que está no alcance. Sem direção: o som sai de dentro da cabeça de quem ouve, mais
    // baixo quanto mais longe
    private static void rumble(ServerPlayer player, int stage) {
        ServerLevel level = player.serverLevel();
        double radius = stage >= 4 ? 32.0 : stage >= 2 ? 10.0 : 16.0;
        boolean directional = stage < 3;
        BlockState ground = level.getBlockState(player.blockPosition());
        SoundEvent source = ground.isAir() ? SoundEvents.ROOTED_DIRT_BREAK : ground.getSoundType().getBreakSound();
        Holder<SoundEvent> sound = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(source);
        long seed = level.getRandom().nextLong();
        for (ServerPlayer listener : level.players()) {
            double distance = listener.distanceTo(player);
            if (distance > radius) {
                continue;
            }
            boolean own = listener == player;
            Vec3 at = directional || own ? player.position() : listener.getEyePosition();
            float volume = own ? 0.25f : directional ? 1.0f : (float) Math.max(0.05, 1.0 - distance / radius);
            listener.connection.send(new ClientboundSoundPacket(sound, SoundSource.PLAYERS, at.x, at.y, at.z, volume, 0.6f, seed));
            // As lascas são para os outros: dentro da rocha não há luz, e quem cava só via quadrados pretos na cara
            if (!own && !ground.isAir()) {
                level.sendParticles(listener, new BlockParticleOption(ParticleTypes.BLOCK, ground), false, player.getX(),
                        player.getY() + 0.3, player.getZ(), 8, 0.3, 0.3, 0.3, 0.1);
            }
        }
    }

    static void sense(ServerPlayer player, int stage) {
        StructureSense.sense(player, stage >= 2 ? StructureSense.FAR_CHUNKS : StructureSense.BASE_CHUNKS,
                MinhocaRegistry.DESERT_SENSE.get());
    }

    static void leave(ServerPlayer player) {
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
        if (DIGGING.containsKey(player.getUUID())) {
            emerge(player);
            // Perdeu a forma embaixo da terra (trocou de origem): sai para cima, no primeiro lugar em que cabe
            if (player.isAlive() && !player.hasDisconnected() && touches(player.level(), body(player), true)) {
                surface(player);
            }
        }
    }

    private static void surface(ServerPlayer player) {
        Level level = player.level();
        AABB body = player.getBoundingBox();
        for (int y = 1; player.getY() + y < level.getMaxBuildHeight(); y++) {
            if (level.noCollision(player, body.move(0, y, 0))) {
                player.teleportTo(player.getX(), player.getY() + y, player.getZ());
                return;
            }
        }
    }

    // ===== Embaixo da terra =====

    // HIGHEST: a terra não a sufoca (o jogo confere o dano antes de o noPhysics dela ser religado)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DIGGING.containsKey(player.getUUID())
                && (event.getSource().is(DamageTypes.IN_WALL) || event.getSource().is(DamageTypeTags.IS_FALL))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target instanceof ServerPlayer player && DIGGING.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (CosmicWorm.isBurrowed(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // O relógio só aparece na recarga do combate
    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.WORM_DIG, CosmicWorm.isForm(player, WormForm.DESERT), 0L, 0, 0L, 0,
                DIG_COOLDOWN.end(player), COMBAT_COOLDOWN_TICKS);
    }
}
