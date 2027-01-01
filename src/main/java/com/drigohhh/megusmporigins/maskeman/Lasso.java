package com.drigohhh.megusmporigins.maskeman;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.maskeman.MaskemanRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O laço da Máscara do Covarde: com ela no rosto, usar um Laço numa criatura ou num jogador com menos de 30 de vida o
// prende (a vida só conta na hora de laçar: curar depois não solta). Quem foi laçado não anda nem ataca, só é arrastado;
// quem segura corre e pula normal. A distância nunca arrebenta a corda: longe demais (num teleporte), o laçado é trazido
// de uma vez. Ela se solta quando:
// - quem segura clica de novo em quem laçou, tira ou troca a máscara (o Laço volta para ele);
// - quem segura sofre 3 corações de dano somados desde que laçou, ou o jogador laçado escapa apertando espaço sem parar
//   (cada aperto é um pulinho que o servidor percebe, como o espaço do Pinóquio petrificado), ou um dos dois morre, sai
//   do jogo ou muda de dimensão (o Laço cai no chão).
// Quem foi laçado leva o atributo megusmp_origins:lassoed_by (o id de quem segura + 1): com ele os clientes desenham a corda
// âmbar (LassoClient) e o jogador laçado fica parado e é puxado pelo próprio cliente, que é quem o move. As criaturas
// são puxadas aqui, no servidor, e as partículas da corda saem daqui.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Lasso {
    private static final float MAX_CAPTURE_HEALTH = 30.0f;
    // Folga da corda antes de puxar e a força do puxão (a mesma do Laço vanilla); longe assim, o laçado vem de uma vez
    public static final double SLACK = 4.0;
    public static final double PULL = 0.4;
    private static final double SNAP_DISTANCE = 16.0;
    private static final float BREAK_DAMAGE = 6.0f;
    // A fuga: 15 pulinhos, perdendo 1 por segundo (segurar o espaço solta, mas bem devagar)
    private static final int ESCAPE_JUMPS = 15;
    private static final int ESCAPE_DECAY_TICKS = 20;
    private static final double ESCAPE_JUMP = 0.1;
    private static final int PARTICLE_TICKS = 4;
    private static final int PARTICLES_PER_BURST = 2;
    // Âmbar
    public static final int ROPE_COLOR = 0xFFBF00;
    private static final DustParticleOptions ROPE_DUST = new DustParticleOptions(
            new Vector3f((ROPE_COLOR >> 16 & 0xFF) / 255f, (ROPE_COLOR >> 8 & 0xFF) / 255f, (ROPE_COLOR & 0xFF) / 255f), 0.8f);

    private static final ResourceLocation HELD_ID = MeguSMPOrigins.id("lasso_held");
    private static final ResourceLocation FROZEN_SPEED_ID = MeguSMPOrigins.id("lasso_frozen_speed");
    private static final ResourceLocation FROZEN_FLYING_ID = MeguSMPOrigins.id("lasso_frozen_flying");
    private static final ResourceLocation FROZEN_JUMP_ID = MeguSMPOrigins.id("lasso_frozen_jump");

    private static final class Tether {
        final UUID holder;
        final UUID target;
        float damageTaken;
        int escape;

        Tether(UUID holder, UUID target) {
            this.holder = holder;
            this.target = target;
        }
    }

    // Cada um segura um laço só, e cada criatura está em um laço só (só no servidor)
    private static final Map<UUID, Tether> BY_HOLDER = new HashMap<>();
    private static final Map<UUID, Tether> BY_TARGET = new HashMap<>();

    private Lasso() {}

    // Vale nos dois lados: o id de rede de quem segura o laço de quem, ou -1
    public static int holderId(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(MaskemanRegistry.LASSOED_BY);
        return instance == null ? -1 : (int) instance.getValue() - 1;
    }

    public static boolean isLassoed(LivingEntity entity) {
        return holderId(entity) >= 0;
    }

    // O puxão da corda, igual ao do Laço vanilla (usado aqui e no cliente do jogador laçado)
    public static Vec3 pull(Vec3 motion, Entity target, Entity holder, double distance) {
        double dx = (holder.getX() - target.getX()) / distance;
        double dy = (holder.getY() - target.getY()) / distance;
        double dz = (holder.getZ() - target.getZ()) / distance;
        return motion.add(Math.copySign(dx * dx * PULL, dx), Math.copySign(dy * dy * PULL, dy), Math.copySign(dz * dz * PULL, dz));
    }

    // ===== Laçar e soltar =====

    // HIGH: antes do uso vanilla do Laço. No cliente só confirma o clique (para o braço balançar); quem decide é o servidor
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        // Laçado, não mexe em criatura nenhuma (nada de montar num cavalo para fugir)
        if (isLassoed(player)) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity target)) {
            return;
        }
        boolean ownCatch = holderId(target) == player.getId();
        boolean throwing = !ownCatch && CowardMask.isCoward(player) && event.getItemStack().is(Items.LEAD);
        if (!ownCatch && !throwing) {
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (!(player instanceof ServerPlayer holder)) {
            return;
        }
        if (ownCatch) {
            Tether tether = BY_HOLDER.get(holder.getUUID());
            if (tether != null && tether.target.equals(target.getUUID())) {
                release(holder.server, tether, true);
            }
            return;
        }
        String refusal = refusal(holder, target);
        if (refusal != null) {
            holder.displayClientMessage(Component.literal(refusal), true);
            return;
        }
        if (!holder.getAbilities().instabuild) {
            event.getItemStack().shrink(1);
        }
        capture(holder, target);
    }

    @Nullable
    private static String refusal(ServerPlayer holder, LivingEntity target) {
        if (BY_HOLDER.containsKey(holder.getUUID())) {
            return "Você já está segurando alguém no laço";
        }
        if (!(target instanceof Mob) && !(target instanceof Player)) {
            return "Não dá para laçar isso";
        }
        if (MediadorAllies.isAlly(holder, target)) {
            return "Não dá para laçar um aliado";
        }
        if (target instanceof Player player && (player.isSpectator() || player.getAbilities().invulnerable
                || ClockworkBody.state(player) != ClockworkBody.NORMAL)) {
            return "Não dá para laçar esse jogador agora";
        }
        if (BY_TARGET.containsKey(target.getUUID()) || isLassoed(target)) {
            return "Essa criatura já está laçada";
        }
        if (target.getHealth() >= MAX_CAPTURE_HEALTH) {
            return "Forte demais para laçar: precisa ter menos de 30 de vida";
        }
        return null;
    }

    private static void capture(ServerPlayer holder, LivingEntity target) {
        Tether tether = new Tether(holder.getUUID(), target.getUUID());
        BY_HOLDER.put(tether.holder, tether);
        BY_TARGET.put(tether.target, tether);
        target.stopRiding();
        if (target instanceof Leashable leashable && leashable.isLeashed()) {
            leashable.dropLeash(true, true);
        }
        if (target instanceof Mob mob) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        Modifiers.set(target, MaskemanRegistry.LASSOED_BY, HELD_ID, holder.getId() + 1, AttributeModifier.Operation.ADD_VALUE);
        freeze(target);

        target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEASH_KNOT_PLACE,
                SoundSource.PLAYERS, 1.0f, 1.0f);
        holder.displayClientMessage(Component.literal("Você laçou " + target.getName().getString() + "!")
                .withStyle(ChatFormatting.GOLD), true);
        if (target instanceof ServerPlayer player) {
            escapeMessage(player, tether);
        }
    }

    // Parado: sem andar, voar ou pular; o jogador laçado só dá o pulinho da fuga
    private static void freeze(LivingEntity target) {
        Modifiers.set(target, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Modifiers.set(target, Attributes.FLYING_SPEED, FROZEN_FLYING_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        double jump = target.getAttributeValue(Attributes.JUMP_STRENGTH);
        double factor = target instanceof Player && jump > 0 ? ESCAPE_JUMP / jump - 1 : -1.0;
        Modifiers.set(target, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID, factor, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static void unfreeze(LivingEntity target) {
        Modifiers.remove(target, MaskemanRegistry.LASSOED_BY, HELD_ID);
        Modifiers.remove(target, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID);
        Modifiers.remove(target, Attributes.FLYING_SPEED, FROZEN_FLYING_ID);
        Modifiers.remove(target, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID);
    }

    // Soltar: o Laço volta para quem segurava (giveBack) ou cai onde estava o laçado
    private static void release(MinecraftServer server, Tether tether, boolean giveBack) {
        BY_HOLDER.remove(tether.holder);
        BY_TARGET.remove(tether.target);
        ServerPlayer holder = server.getPlayerList().getPlayer(tether.holder);
        LivingEntity target = find(server, tether.target);
        if (target != null) {
            unfreeze(target);
            target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEASH_KNOT_BREAK,
                    SoundSource.PLAYERS, 1.0f, 1.0f);
        }
        if (holder != null && holder.getAbilities().instabuild) {
            return;
        }
        ItemStack lead = new ItemStack(Items.LEAD);
        if (giveBack && holder != null && holder.isAlive()) {
            holder.getInventory().placeItemBackInInventory(lead);
        } else if (target != null) {
            drop(target.level(), target.position(), lead);
        } else if (holder != null) {
            drop(holder.level(), holder.position(), lead);
        }
    }

    private static void drop(Level level, Vec3 pos, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, pos.x, pos.y + 0.5, pos.z, stack);
        item.setDefaultPickUpDelay();
        level.addFreshEntity(item);
    }

    @Nullable
    private static LivingEntity find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof LivingEntity living) {
                return living;
            }
        }
        return null;
    }

    // ===== A corda a cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (BY_HOLDER.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Tether tether : List.copyOf(BY_HOLDER.values())) {
            ServerPlayer holder = server.getPlayerList().getPlayer(tether.holder);
            Entity found = holder == null ? null : holder.serverLevel().getEntity(tether.target);
            if (holder == null || !holder.isAlive() || !(found instanceof LivingEntity target) || !target.isAlive()) {
                release(server, tether, false);
                continue;
            }
            if (!CowardMask.isCoward(holder)) {
                release(server, tether, true);
                continue;
            }
            tickTether(holder, target, tether);
        }
    }

    private static void tickTether(ServerPlayer holder, LivingEntity target, Tether tether) {
        // O id de rede muda quando alguém volta de outra dimensão: a corda acompanha
        Modifiers.set(target, MaskemanRegistry.LASSOED_BY, HELD_ID, holder.getId() + 1, AttributeModifier.Operation.ADD_VALUE);
        if (target.tickCount % ESCAPE_DECAY_TICKS == 0 && tether.escape > 0) {
            tether.escape--;
            if (target instanceof ServerPlayer player) {
                escapeMessage(player, tether);
            }
        }
        double distance = target.distanceTo(holder);
        if (distance > SNAP_DISTANCE) {
            if (target instanceof ServerPlayer player) {
                player.teleportTo(holder.serverLevel(), holder.getX(), holder.getY(), holder.getZ(), player.getYRot(), player.getXRot());
            } else {
                target.teleportTo(holder.getX(), holder.getY(), holder.getZ());
            }
        } else if (!(target instanceof Player) && distance > SLACK) {
            target.setDeltaMovement(pull(target.getDeltaMovement(), target, holder, distance));
            target.checkSlowFallDistance();
        }
        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
        }
        if (target instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
        }
        if (target.tickCount % PARTICLE_TICKS == 0) {
            ropeParticles(holder, target);
        }
    }

    // Algumas partículas âmbar ao longo da corda, na mesma curva que o cliente desenha
    private static void ropeParticles(ServerPlayer holder, LivingEntity target) {
        Vec3 start = ropeStart(target, 1.0f);
        Vec3 end = holder.getRopeHoldPosition(1.0f);
        Vec3 span = end.subtract(start);
        ServerLevel level = holder.serverLevel();
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < PARTICLES_PER_BURST; i++) {
            float t = target.getRandom().nextFloat();
            batch.add(ROPE_DUST, start.x + span.x * t, start.y + sag((float) span.y, t), start.z + span.z * t,
                    1, 0.02, 0.02, 0.02, 0.0);
        }
        batch.send();
    }

    // Onde a corda prende em quem foi laçado (o mesmo ponto do Laço vanilla, girado com o corpo)
    public static Vec3 ropeStart(LivingEntity target, float partialTick) {
        double yaw = target.getPreciseBodyRotation(partialTick) * Mth.DEG_TO_RAD + Math.PI / 2;
        Vec3 offset = target.getLeashOffset(partialTick);
        double x = Math.cos(yaw) * offset.z + Math.sin(yaw) * offset.x;
        double z = Math.sin(yaw) * offset.z - Math.cos(yaw) * offset.x;
        return new Vec3(Mth.lerp(partialTick, target.xo, target.getX()) + x,
                Mth.lerp(partialTick, target.yo, target.getY()) + offset.y,
                Mth.lerp(partialTick, target.zo, target.getZ()) + z);
    }

    // A altura da corda num ponto t (0 a 1) do caminho, com a barriga do Laço vanilla
    public static float sag(float height, float t) {
        return height > 0.0F ? height * t * t : height - height * (1.0F - t) * (1.0F - t);
    }

    // ===== O que arrebenta a corda =====

    // 3 corações de dano somados em quem segura
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer holder)) {
            return;
        }
        Tether tether = BY_HOLDER.get(holder.getUUID());
        if (tether == null) {
            return;
        }
        tether.damageTaken += event.getNewDamage();
        if (tether.damageTaken >= BREAK_DAMAGE) {
            release(holder.server, tether, false);
            holder.displayClientMessage(Component.literal("O laço arrebentou!").withStyle(ChatFormatting.RED), true);
            if (holder.server.getPlayerList().getPlayer(tether.target) instanceof ServerPlayer freed) {
                freed.displayClientMessage(Component.literal("O laço arrebentou! Você está livre").withStyle(ChatFormatting.GREEN), true);
            }
        }
    }

    // A fuga: cada pulinho do jogador laçado conta
    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Tether tether = BY_TARGET.get(player.getUUID());
        if (tether == null) {
            return;
        }
        tether.escape++;
        if (tether.escape >= ESCAPE_JUMPS) {
            release(player.server, tether, false);
            player.displayClientMessage(Component.literal("Você se soltou do laço!").withStyle(ChatFormatting.GREEN), true);
            if (player.server.getPlayerList().getPlayer(tether.holder) instanceof ServerPlayer holder) {
                holder.displayClientMessage(Component.literal(player.getName().getString() + " se soltou do laço!")
                        .withStyle(ChatFormatting.RED), true);
            }
        } else {
            escapeMessage(player, tether);
        }
    }

    private static void escapeMessage(ServerPlayer player, Tether tether) {
        player.displayClientMessage(Component.literal("Você foi laçado! Aperte ESPAÇO sem parar para se soltar ("
                + tether.escape + "/" + ESCAPE_JUMPS + ")").withStyle(ChatFormatting.RED), true);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().getServer() instanceof MinecraftServer server) {
            releaseInvolving(server, event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            releaseInvolving(player.server, player.getUUID());
        }
    }

    private static void releaseInvolving(MinecraftServer server, UUID id) {
        Tether held = BY_HOLDER.get(id);
        if (held != null) {
            release(server, held, false);
        }
        Tether caught = BY_TARGET.get(id);
        if (caught != null) {
            release(server, caught, false);
        }
    }

    // Os laços não ficam salvos: ao desligar o servidor, os Laços caem no chão
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Tether tether : List.copyOf(BY_HOLDER.values())) {
            release(event.getServer(), tether, false);
        }
    }

    // ===== Quem foi laçado não ataca =====

    // Nem com as próprias mãos, nem com flechas ou explosões (nos dois lados os atributos dizem quem está laçado)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof LivingEntity attacker && isLassoed(attacker)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (isLassoed(event.getEntity()) && event.getNewAboutToBeSetTarget() != null) {
            event.setCanceled(true);
        }
    }

    // O jogador laçado também não usa nada nem mexe em blocos (nada de pérola do Ender para fugir)
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        cancelIfLassoed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfLassoed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        cancelIfLassoed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        cancelIfLassoed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        cancelIfLassoed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        cancelIfLassoed(event.getPlayer(), event);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancelIfLassoed(player, event);
        }
    }

    private static <T extends Event & ICancellableEvent> void cancelIfLassoed(@Nullable Player player, T event) {
        if (player != null && isLassoed(player)) {
            event.setCanceled(true);
        }
    }
}
