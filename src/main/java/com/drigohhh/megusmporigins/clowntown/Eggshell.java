package com.drigohhh.megusmporigins.clowntown;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Casca de Ovo (skill 2 da Clown Town; o poder do NeoOrigins só roda /megusmp_origins_eggshell): a palhaça faz pose de taunt por
// POSE_TICKS, de braços erguidos como o evocador (a pose de braços do Mindless Dungeon, desenhada pelo EggshellClient).
// - Na pose ela anda com Lentidão II (um modificador de velocidade, não o efeito) e não ataca, não usa itens e não mexe
//   em blocos: o clique não faz nada (nos dois lados, pelo atributo sincronizado megusmp_origins:eggshell_pose).
// - O primeiro golpe corpo a corpo de um jogador ou mob (o causador é quem bate, sem projétil, magia ou explosão no
//   meio) é anulado: quem bateu leva Fraqueza II e Lentidão II por 5s, com o som de escudo quebrando e partículas de
//   aldeão bravo e de crítico nele, e a pose acaba. Golpe de aliado (FTB Teams, MediadorAllies) também não dói, mas não
//   dá counter e a pose continua. Projéteis, magias e explosões machucam normalmente.
// - Recarga do MeguSMP Origins, contada a partir do uso: 30s se acertou o counter, 15s se ninguém bateu. O relógio do ovo acima
//   da fome mostra a pose e depois a recarga (SkillClock.EGGSHELL).
// Morrer, sair do jogo ou trocar de dimensão encerra a pose.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Eggshell {
    public static final int POSE_TICKS = 30;
    private static final int MISS_COOLDOWN_TICKS = 15 * 20;
    private static final int COUNTER_COOLDOWN_TICKS = 30 * 20;
    private static final int DEBUFF_TICKS = 5 * 20;
    private static final int DEBUFF_AMPLIFIER = 1;
    // Lentidão II: -15% por nível, na velocidade final
    private static final double POSE_SLOW = -0.30;

    private static final ResourceLocation POSE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "eggshell_pose");
    private static final ResourceLocation SLOW_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "eggshell_slow");

    // Só no servidor: o gameTime de uso e de fim de cada pose em andamento
    private record Pose(long usedAt, long endsAt) {}

    private static final Map<UUID, Pose> POSES = new HashMap<>();

    private Eggshell() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isPosing(Player player) {
        return player.getAttributeValue(ClownTownRegistry.EGGSHELL_POSE) > 0;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_eggshell")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!DelusionsGift.isClownTown(player) || !SkillClocks.freshPress(player, SkillClock.EGGSHELL)
                || POSES.containsKey(player.getUUID()) || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        long now = player.level().getGameTime();
        // A recarga muda de tamanho (15s ou 30s): o que fica salvo é o fim dela, e não o uso
        if (SkillClocks.refuseIfCooling(player, player.getData(ClownTownRegistry.EGGSHELL_COOLDOWN_END), 0,
                "Casca de Ovo")) {
            return;
        }
        POSES.put(player.getUUID(), new Pose(now, now + POSE_TICKS));
        player.setData(ClownTownRegistry.EGGSHELL_COOLDOWN_END, now + MISS_COOLDOWN_TICKS);
        player.stopUsingItem();
        setModifier(player.getAttribute(ClownTownRegistry.EGGSHELL_POSE), POSE_ID, 1.0,
                AttributeModifier.Operation.ADD_VALUE);
        setModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), SLOW_ID, POSE_SLOW,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EVOKER_CAST_SPELL,
                SoundSource.PLAYERS, 0.8f, 1.5f);
    }

    private static void setModifier(AttributeInstance attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        if (attribute != null && attribute.getModifier(id) == null) {
            attribute.addTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(AttributeInstance attribute, ResourceLocation id) {
        if (attribute != null) {
            attribute.removeModifier(id);
        }
    }

    // Só no servidor: tira a pose (sem mexer na recarga)
    private static void end(ServerPlayer player) {
        POSES.remove(player.getUUID());
        removeModifier(player.getAttribute(ClownTownRegistry.EGGSHELL_POSE), POSE_ID);
        removeModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), SLOW_ID);
    }

    // ===== O counter =====

    // HIGH: antes dos outros, para o golpe nem chegar a contar
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Pose pose = POSES.get(player.getUUID());
        if (pose == null || !isMelee(event.getSource())) {
            return;
        }
        LivingEntity attacker = (LivingEntity) event.getSource().getEntity();
        event.setCanceled(true);
        if (MediadorAllies.isAlly(player, attacker)) {
            return;
        }
        counter(player, attacker, pose);
    }

    // Golpe direto: quem causa é quem bate (sem projétil no meio), e não é explosão (a do creeper vem dele mesmo) nem
    // espinhos
    private static boolean isMelee(DamageSource source) {
        Entity direct = source.getDirectEntity();
        return direct instanceof LivingEntity && direct == source.getEntity()
                && !source.is(DamageTypeTags.IS_EXPLOSION) && !source.is(DamageTypes.THORNS);
    }

    private static void counter(ServerPlayer player, LivingEntity attacker, Pose pose) {
        end(player);
        player.setData(ClownTownRegistry.EGGSHELL_COOLDOWN_END, pose.usedAt() + COUNTER_COOLDOWN_TICKS);
        attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, DEBUFF_TICKS, DEBUFF_AMPLIFIER), player);
        attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DEBUFF_TICKS, DEBUFF_AMPLIFIER), player);
        ServerLevel level = player.serverLevel();
        double x = attacker.getX();
        double y = attacker.getY() + attacker.getBbHeight() * 0.7;
        double z = attacker.getZ();
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, x, y, z, 6, 0.4, 0.3, 0.4, 0.0);
        level.sendParticles(ParticleTypes.CRIT, x, y, z, 20, 0.4, 0.4, 0.4, 0.3);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS,
                1.0f, 1.0f);
    }

    // ===== Sem atacar nem usar itens na pose (nos dois lados, para o cliente nem tentar) =====

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (isPosing(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (isPosing(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (isPosing(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (isPosing(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (isPosing(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isPosing(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // ===== A cada tick: o fim da pose e o relógio =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        Pose pose = POSES.get(player.getUUID());
        if (pose != null && (now >= pose.endsAt() || !DelusionsGift.isClownTown(player))) {
            end(player);
            pose = null;
        }
        if (player.isUsingItem() && pose != null) {
            player.stopUsingItem();
        }
        SkillClocks.sync(player, SkillClock.EGGSHELL, DelusionsGift.isClownTown(player),
                pose == null ? 0L : pose.endsAt(), POSE_TICKS, 0L, 0,
                player.getData(ClownTownRegistry.EGGSHELL_COOLDOWN_END), 0);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && POSES.containsKey(player.getUUID())) {
            end(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && POSES.containsKey(player.getUUID())) {
            end(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && POSES.containsKey(player.getUUID())) {
            end(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        POSES.clear();
    }
}
