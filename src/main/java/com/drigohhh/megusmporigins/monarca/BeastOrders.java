package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.BeastMenuPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Comando das Bestas (skill 3 do Monarca Espectral; o poder do NeoOrigins só roda /megusmp_origins_beast_orders): as
// ordens do Pacto com Familiar da Bruxa Coração, só que valendo para todos os espectros do Monarca de uma vez (as
// bestas convocadas pela Utopia e o que elas invocam). As ordens são do Monarca, não de cada besta: quem for
// convocado depois já chega obedecendo.
// - toque: inimigo na mira, todas atacam; aliado na mira, todas vão protegê-lo; mirando em nada, alterna entre
//   seguir o Monarca e chamá-las para perto (teleporte);
// - segurando: abre o menu de ordens (BeastOrdersScreen) com quem estava na mira; os botões voltam como
//   BeastCommandPayload e caem em order().
// O que cada ordem muda na IA fica em Spectres (os goals consultam anchor, isPassive, isStaying e orderedTarget).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class BeastOrders {
    public static final byte ORDER_ATTACK = 0;
    public static final byte ORDER_PROTECT = 1;
    public static final byte ORDER_PASSIVE = 2;
    public static final byte ORDER_STAY = 3;
    public static final byte ORDER_CALL = 4;

    private static final double AIM_RANGE = 32.0;
    // Segurando a skill 3 por isso, abre o menu; soltando antes, é um toque
    private static final int HOLD_TICKS = 8;

    // As ordens em vigor de cada Monarca (só no servidor; não ficam salvas, como os próprios espectros)
    private static final class State {
        boolean passive;
        boolean staying;
        @Nullable UUID guarded;
        @Nullable UUID ordered;
        // O próximo toque mirando em nada é "chamar" (o anterior foi "seguir")
        boolean nextIsCall;
    }

    private record Press(int startTick, @Nullable UUID target) {}

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final Map<UUID, Press> PRESSES = new HashMap<>();
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();
    // Quem estava na mira quando o menu abriu
    private static final Map<UUID, UUID> MENU_TARGETS = new HashMap<>();

    private BeastOrders() {}

    private static State state(ServerPlayer owner) {
        return STATES.computeIfAbsent(owner.getUUID(), id -> new State());
    }

    // ===== Consultas da IA dos espectros (Spectres) =====

    // Quem os espectros seguem e defendem: o aliado protegido, se ainda dá para protegê-lo; senão, o Monarca
    static LivingEntity anchor(ServerPlayer owner) {
        LivingEntity guarded = guarded(owner);
        return guarded != null ? guarded : owner;
    }

    static boolean isPassive(ServerPlayer owner) {
        State state = STATES.get(owner.getUUID());
        return state != null && state.passive;
    }

    static boolean isStaying(ServerPlayer owner) {
        State state = STATES.get(owner.getUUID());
        return state != null && state.staying;
    }

    // O alvo mandado pelo "Atacar": vale até no modo passivo
    static boolean isOrderedTarget(ServerPlayer owner, @Nullable Entity target) {
        State state = STATES.get(owner.getUUID());
        return state != null && target != null && target.getUUID().equals(state.ordered);
    }

    @Nullable
    private static LivingEntity guarded(ServerPlayer owner) {
        State state = STATES.get(owner.getUUID());
        if (state == null || state.guarded == null) {
            return null;
        }
        Entity entity = owner.serverLevel().getEntity(state.guarded);
        return entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved() ? living : null;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_beast_orders")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer owner) {
        if (!PossessionCaster.isMonarca(owner) || owner.isSpectator() || !freshPress(owner)
                || PRESSES.containsKey(owner.getUUID())) {
            return;
        }
        LivingEntity target = aimedTarget(owner);
        UUID targetId = target == null ? null : target.getUUID();
        if (SkillKeyPayload.isHeld(owner)) {
            PRESSES.put(owner.getUUID(), new Press(owner.server.getTickCount(), targetId));
        } else {
            tap(owner, targetId);
        }
    }

    private static boolean freshPress(ServerPlayer owner) {
        int presses = SkillKeyPayload.presses(owner);
        Integer last = LAST_PRESS.put(owner.getUUID(), presses);
        return last == null || presses > last;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Press> item : List.copyOf(PRESSES.entrySet())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(item.getKey());
            Press press = item.getValue();
            if (owner == null) {
                PRESSES.remove(item.getKey());
            } else if (!SkillKeyPayload.isHeld(owner)) {
                PRESSES.remove(item.getKey());
                tap(owner, press.target());
            } else if (server.getTickCount() - press.startTick() >= HOLD_TICKS) {
                PRESSES.remove(item.getKey());
                openMenu(owner, press.target());
            }
        }

        // O aliado protegido morreu, saiu ou foi para outro mundo: voltam para o Monarca
        if (server.getTickCount() % 5 == 0) {
            for (Map.Entry<UUID, State> item : STATES.entrySet()) {
                State state = item.getValue();
                if (state.guarded == null) {
                    continue;
                }
                ServerPlayer owner = server.getPlayerList().getPlayer(item.getKey());
                if (owner != null && guarded(owner) == null) {
                    state.guarded = null;
                    say(owner, "Suas bestas voltaram a te seguir.");
                }
            }
        }
    }

    // Toque: inimigo na mira, atacam; aliado na mira, protegem; mira em nada, alterna entre seguir e chamar
    private static void tap(ServerPlayer owner, @Nullable UUID targetId) {
        if (!PossessionCaster.isMonarca(owner) || owner.isSpectator() || !hasBeasts(owner)) {
            return;
        }
        State state = state(owner);
        LivingEntity target = livingTarget(owner, targetId);
        if (target != null) {
            state.nextIsCall = false;
            if (MediadorAllies.isAlly(owner, target)) {
                guard(owner, target);
            } else {
                attack(owner, target);
            }
        } else if (state.nextIsCall) {
            state.nextIsCall = false;
            call(owner);
        } else {
            state.nextIsCall = true;
            follow(owner);
        }
    }

    private static boolean hasBeasts(ServerPlayer owner) {
        if (Spectres.spectresOf(owner).isEmpty()) {
            owner.displayClientMessage(Component.literal("Nenhuma besta sua está em campo.").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        return true;
    }

    @Nullable
    private static LivingEntity livingTarget(ServerPlayer owner, @Nullable UUID targetId) {
        Entity entity = targetId == null ? null : owner.serverLevel().getEntity(targetId);
        return entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator() ? living : null;
    }

    // Quem está na mira (até AIM_RANGE blocos, sem parede no meio), inimigo ou aliado, menos os espectros dele mesmo
    @Nullable
    private static LivingEntity aimedTarget(ServerPlayer owner) {
        Vec3 eye = owner.getEyePosition();
        Vec3 look = owner.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(AIM_RANGE));
        HitResult wall = owner.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        if (wall.getType() != HitResult.Type.MISS) {
            end = wall.getLocation();
        }
        AABB area = owner.getBoundingBox().expandTowards(look.scale(AIM_RANGE)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(owner, eye, end, area,
                entity -> entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()
                        && !(entity instanceof ArmorStand) && Spectres.ownerOf(entity) != owner,
                eye.distanceToSqr(end));
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    // ===== Menu (segurando a skill 3) =====

    private static void openMenu(ServerPlayer owner, @Nullable UUID targetId) {
        if (!PossessionCaster.isMonarca(owner) || owner.isSpectator()) {
            return;
        }
        State state = STATES.get(owner.getUUID());
        byte flags = 0;
        if (state != null && state.passive) {
            flags |= BeastMenuPayload.FLAG_PASSIVE;
        }
        if (state != null && state.staying) {
            flags |= BeastMenuPayload.FLAG_STAYING;
        }
        Component targetName = Component.empty();
        LivingEntity target = livingTarget(owner, targetId);
        if (target != null) {
            MENU_TARGETS.put(owner.getUUID(), target.getUUID());
            flags |= BeastMenuPayload.FLAG_TARGET;
            if (MediadorAllies.isAlly(owner, target)) {
                flags |= BeastMenuPayload.FLAG_ALLY;
            }
            targetName = target.getName();
        } else {
            MENU_TARGETS.remove(owner.getUUID());
        }
        LivingEntity guarded = guarded(owner);
        if (guarded != null) {
            flags |= BeastMenuPayload.FLAG_GUARDING;
        }
        PacketDistributor.sendToPlayer(owner, new BeastMenuPayload(Spectres.countBeasts(owner), flags, targetName,
                guarded == null ? Component.empty() : guarded.getName()));
    }

    // Uma ordem do menu (BeastCommandPayload)
    public static void order(ServerPlayer owner, byte order) {
        if (!PossessionCaster.isMonarca(owner) || owner.isSpectator() || !hasBeasts(owner)) {
            return;
        }
        State state = state(owner);
        state.nextIsCall = false;
        switch (order) {
            case ORDER_ATTACK -> {
                LivingEntity target = livingTarget(owner, MENU_TARGETS.get(owner.getUUID()));
                if (target == null) {
                    say(owner, "O alvo escapou.");
                } else if (MediadorAllies.isAlly(owner, target)) {
                    guard(owner, target);
                } else {
                    attack(owner, target);
                }
            }
            case ORDER_PROTECT -> {
                state.passive = false;
                state.guarded = null;
                state.staying = false;
                say(owner, "Suas bestas vão te seguir e te proteger.");
                playOrderSound(owner, 1.0f);
            }
            case ORDER_PASSIVE -> {
                state.passive = true;
                state.guarded = null;
                state.staying = false;
                calmDown(owner, state);
                say(owner, "Suas bestas vão só te seguir, sem lutar.");
                playOrderSound(owner, 0.8f);
            }
            case ORDER_STAY -> {
                state.staying = !state.staying;
                state.guarded = null;
                calmDown(owner, state);
                if (state.staying) {
                    for (Mob mob : Spectres.spectresOf(owner)) {
                        mob.getNavigation().stop();
                    }
                }
                say(owner, state.staying ? "Suas bestas ficaram paradas." : "Suas bestas voltaram a andar.");
                playOrderSound(owner, 1.2f);
            }
            case ORDER_CALL -> call(owner);
            default -> {
            }
        }
    }

    // ===== As ordens =====

    private static void attack(ServerPlayer owner, LivingEntity target) {
        State state = state(owner);
        state.staying = false;
        state.ordered = target.getUUID();
        int attacking = 0;
        for (Mob mob : Spectres.spectresOf(owner)) {
            if (Spectres.canBeOrderedToAttack(mob, owner, target)) {
                mob.setTarget(target);
                attacking++;
            }
        }
        if (attacking == 0) {
            state.ordered = null;
            say(owner, "Suas bestas não podem atacar " + target.getName().getString() + ".");
            return;
        }
        owner.displayClientMessage(Component.literal("Suas bestas partem para cima de ").append(target.getName())
                .append("!").withStyle(ChatFormatting.DARK_AQUA), true);
        playOrderSound(owner, 0.7f);
    }

    // Protege um aliado: seguem ele (no lugar do Monarca) e atacam quem o machuca e quem ele ataca. Proteger é lutar,
    // então sai do modo passivo. Acaba se o aliado morrer, sair ou trocar de dimensão, ou com outra ordem (menos Atacar).
    private static void guard(ServerPlayer owner, LivingEntity ally) {
        if (ally == owner) {
            follow(owner);
            return;
        }
        State state = state(owner);
        state.passive = false;
        state.staying = false;
        state.guarded = ally.getUUID();
        calmDown(owner, state);
        owner.displayClientMessage(Component.literal("Suas bestas vão proteger ").append(ally.getName())
                .append(".").withStyle(ChatFormatting.DARK_AQUA), true);
        playOrderSound(owner, 1.0f);
    }

    // Voltam a seguir o Monarca (no modo em que estavam: protegendo ou passivas)
    private static void follow(ServerPlayer owner) {
        State state = state(owner);
        state.guarded = null;
        state.staying = false;
        calmDown(owner, state);
        say(owner, "Suas bestas estão te seguindo.");
        playOrderSound(owner, 1.0f);
    }

    private static void call(ServerPlayer owner) {
        State state = state(owner);
        state.guarded = null;
        state.staying = false;
        calmDown(owner, state);
        for (Mob mob : Spectres.spectresOf(owner)) {
            Spectres.teleportNear(mob, owner);
            mob.getNavigation().stop();
        }
        say(owner, "Suas bestas vieram até você.");
        owner.serverLevel().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    // Esquecem o alvo atual (o mandado e o que escolheram sozinhas)
    private static void calmDown(ServerPlayer owner, State state) {
        state.ordered = null;
        for (Mob mob : Spectres.spectresOf(owner)) {
            mob.setTarget(null);
        }
    }

    // O alvo mandado morreu ou sumiu: esquece a ordem (chamado pelos espectros, Spectres)
    static void forgetOrderedTarget(ServerPlayer owner) {
        State state = STATES.get(owner.getUUID());
        if (state != null) {
            state.ordered = null;
        }
    }

    private static void say(ServerPlayer owner, String text) {
        owner.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.DARK_AQUA), true);
    }

    private static void playOrderSound(ServerPlayer owner, float pitch) {
        owner.serverLevel().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.EVOKER_CAST_SPELL,
                SoundSource.PLAYERS, 0.6f, pitch);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        STATES.remove(id);
        PRESSES.remove(id);
        LAST_PRESS.remove(id);
        MENU_TARGETS.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STATES.clear();
        PRESSES.clear();
        LAST_PRESS.clear();
        MENU_TARGETS.clear();
    }
}
