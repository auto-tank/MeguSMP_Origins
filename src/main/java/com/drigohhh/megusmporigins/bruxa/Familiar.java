package com.drigohhh.megusmporigins.bruxa;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.FamiliarMenuPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Pacto com Familiar (Bruxa Coração).
// Passiva: o primeiro gato que a bruxa domestica vira o familiar dela, sempre um gato calico, com 1,5x de dano e 30% mais
// rápido. Ele é eterno: morto, volta para perto dela 1 minuto depois (se ela estiver fora do jogo, quando ela entrar).
// Os gatos domesticados depois são gatos normais. Só existe um familiar por bruxa (FamiliarData).
// - O gato do vanilla não luta pelo dono; o familiar ganha a IA do lobo: ataca quem machuca a bruxa, quem ela ataca e
//   quem o machuca. Nunca ataca a bruxa, o time dela (FTB Teams), os bichos dela nem o que é deles (MediadorAllies).
// - Ataque corpo a corpo de verdade (o do gato vanilla é o da jaguatirica, devagar quando o alvo está longe).
// - Tudo isso é refeito sempre que o gato carrega (IA e bônus não ficam salvos); a marca de familiar fica nos dados
//   persistentes do gato.
// - Ele é só da Bruxa Coração: se a dona trocar de origem, o pacto adormece e o gato some (é guardado como na morte, em
//   FamiliarData); quando ela volta a ser a Bruxa, ele reaparece ao lado dela pelo mesmo caminho da volta da morte. Se
//   ele estava morto, segue esperando o próprio tempo, e só volta para uma Bruxa, como sempre. Se não estava carregado
//   quando ela trocou, some quando carregar (a marca do pacto adormecido fica salva).
// Skill 2 (o poder do NeoOrigins só roda /megusmp_origins_familiar):
// - toque: inimigo na mira, o gato ataca; aliado na mira, o gato vai proteger o aliado; mirando em nada, alterna entre
//   seguir a bruxa e chamar o gato para perto (teleporte);
// - segurando: abre o menu de ordens (FamiliarScreen) com quem estava na mira; os botões voltam como
//   FamiliarCommandPayload e caem em order().
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Familiar {
    public static final byte ORDER_ATTACK = 0;
    public static final byte ORDER_PROTECT = 1;
    public static final byte ORDER_PASSIVE = 2;
    public static final byte ORDER_SIT = 3;
    public static final byte ORDER_CALL = 4;

    private static final String KEY_OWNER = "megusmp_origins_familiar_owner";
    private static final String KEY_PASSIVE = "megusmp_origins_familiar_passive";

    private static final int RESPAWN_TICKS = 60 * 20;
    // Se não deu para pôr o gato no mundo, tenta de novo depois disso
    private static final int RETRY_TICKS = 5 * 20;
    // Logo depois de entrar no jogo ou renascer, não conclui que ela trocou de origem (a marca pode ainda não ter voltado)
    private static final int ORIGIN_GRACE_TICKS = 2 * 20;
    private static final double DAMAGE_BONUS = 0.5;
    private static final double SPEED_BONUS = 0.3;
    private static final double ATTACK_SPEED = 1.25;
    private static final ResourceLocation DAMAGE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "familiar_damage");
    private static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "familiar_speed");

    // Até onde a mira da bruxa pega um alvo para o "Atacar", e até onde o gato ouve as ordens
    private static final double AIM_RANGE = 32.0;
    private static final double ORDER_RANGE = 64.0;

    // Gatos domesticados agora por uma bruxa sem familiar: viram familiar no fim do tick (o evento vem antes do tame)
    private static final Map<Cat, ServerPlayer> PENDING_TAMES = new IdentityHashMap<>();
    // Familiares carregados (só no servidor), com a IA já trocada
    private static final Set<Cat> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
    // Familiares que carregaram com o pacto adormecido (a dona não é mais a Bruxa): somem no fim do tick
    private static final Set<Cat> PENDING_STASH = Collections.newSetFromMap(new IdentityHashMap<>());
    // Quem estava na mira da bruxa quando ela abriu o menu
    private static final Map<UUID, UUID> MENU_TARGETS = new HashMap<>();
    // O alvo mandado pelo "Atacar", pelo UUID do gato: vale até no modo passivo
    private static final Map<UUID, UUID> ORDERED_TARGETS = new HashMap<>();
    // O aliado que cada gato está protegendo, pelo UUID do gato (não fica salvo)
    private static final Map<UUID, UUID> GUARDED = new HashMap<>();

    // Segurando a skill 2 por isso, abre o menu; soltando antes, é um toque
    private static final int HOLD_TICKS = 8;
    // Protegendo um aliado: fica a até GUARD_STAY blocos dele e teleporta a partir de GUARD_TELEPORT
    private static final double GUARD_STAY = 2.5;
    private static final double GUARD_TELEPORT = 16.0;

    private record Press(int startTick, @Nullable UUID target) {}

    // Apertos da skill 2 esperando para saber se são toque ou segurar
    private static final Map<UUID, Press> PRESSES = new HashMap<>();
    // A contagem de apertos no último uso (segurar a tecla não repete; ver SkillKeyPayload)
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();
    // Bruxas cujo próximo toque mirando em nada é "chamar" (o anterior foi "seguir")
    private static final Set<UUID> NEXT_IS_CALL = new HashSet<>();

    private Familiar() {}

    // --- Comandos ---

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
        event.getDispatcher().register(Commands.literal("megusmp_origins_familiar")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
        // Para admins: desfaz o pacto (o gato atual vira um gato normal e o próximo gato domesticado vira o familiar)
        event.getDispatcher().register(Commands.literal("megusmp_origins_familiar_reset")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> {
                            ServerPlayer witch = EntityArgument.getPlayer(ctx, "player");
                            Cat cat = findLoaded(witch.server, witch.getUUID());
                            boolean removed = FamiliarData.get(witch.server).remove(witch.getUUID());
                            if (cat != null) {
                                release(cat);
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(removed
                                    ? "Pacto com familiar de " + witch.getScoreboardName() + " desfeito."
                                    : witch.getScoreboardName() + " não tinha familiar."), true);
                            return removed ? 1 : 0;
                        }))
                .then(Commands.argument("uuid", StringArgumentType.word())
                        .executes(ctx -> {
                            UUID owner;
                            try {
                                owner = UUID.fromString(StringArgumentType.getString(ctx, "uuid"));
                            } catch (IllegalArgumentException e) {
                                ctx.getSource().sendFailure(Component.literal("UUID inválido."));
                                return 0;
                            }
                            MinecraftServer server = ctx.getSource().getServer();
                            Cat cat = findLoaded(server, owner);
                            boolean removed = FamiliarData.get(server).remove(owner);
                            if (cat != null) {
                                release(cat);
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(removed
                                    ? "Pacto com familiar desfeito." : "Esse jogador não tinha familiar."), true);
                            return removed ? 1 : 0;
                        })));
    }

    // --- Skill 2: toque e segurar ---

    // O poder do NeoOrigins roda /megusmp_origins_familiar ao apertar. Se a tecla já foi solta (toque rápido), a ordem sai na
    // hora; se ainda está segura, espera: soltando antes de HOLD_TICKS é um toque, segurando até lá abre o menu. O alvo
    // é sempre o da mira no instante do aperto.
    private static void press(ServerPlayer witch) {
        if (!BruxaCoracao.isWitch(witch) || witch.isSpectator() || !freshPress(witch)
                || PRESSES.containsKey(witch.getUUID())) {
            return;
        }
        Cat cat = findLoaded(witch.server, witch.getUUID());
        LivingEntity target = aimedTarget(witch, cat);
        UUID targetId = target == null ? null : target.getUUID();
        if (SkillKeyPayload.isHeld(witch)) {
            PRESSES.put(witch.getUUID(), new Press(witch.server.getTickCount(), targetId));
        } else {
            tap(witch, targetId);
        }
    }

    private static boolean freshPress(ServerPlayer witch) {
        int presses = SkillKeyPayload.presses(witch);
        Integer last = LAST_PRESS.put(witch.getUUID(), presses);
        return last == null || presses > last;
    }

    private static void tickPresses(MinecraftServer server) {
        if (PRESSES.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Press> item : List.copyOf(PRESSES.entrySet())) {
            ServerPlayer witch = server.getPlayerList().getPlayer(item.getKey());
            Press press = item.getValue();
            if (witch == null) {
                PRESSES.remove(item.getKey());
            } else if (!SkillKeyPayload.isHeld(witch)) {
                PRESSES.remove(item.getKey());
                tap(witch, press.target());
            } else if (server.getTickCount() - press.startTick() >= HOLD_TICKS) {
                PRESSES.remove(item.getKey());
                openMenu(witch, press.target());
            }
        }
    }

    // Toque: inimigo na mira, ataca; aliado na mira, protege o aliado; mira em nada, alterna entre seguir e chamar
    private static void tap(ServerPlayer witch, @Nullable UUID targetId) {
        if (!BruxaCoracao.isWitch(witch) || witch.isSpectator()) {
            return;
        }
        Cat cat = reachableCat(witch);
        if (cat == null) {
            return;
        }
        LivingEntity target = livingTarget(witch, targetId);
        if (target != null) {
            NEXT_IS_CALL.remove(witch.getUUID());
            if (MediadorAllies.isAlly(witch, target)) {
                guard(witch, cat, target);
            } else {
                attack(witch, cat, target);
            }
        } else if (NEXT_IS_CALL.remove(witch.getUUID())) {
            call(witch, cat);
        } else {
            NEXT_IS_CALL.add(witch.getUUID());
            follow(witch, cat);
        }
    }

    // O familiar em condição de ouvir; se não está, avisa por quê
    @Nullable
    private static Cat reachableCat(ServerPlayer witch) {
        FamiliarData.Entry entry = FamiliarData.get(witch.server).get(witch.getUUID());
        if (entry == null) {
            witch.displayClientMessage(Component.literal("Você ainda não tem um familiar: domestique um gato para selar o pacto."), true);
            return null;
        }
        if (entry.isDead()) {
            long left = entry.respawnAt() - witch.server.overworld().getGameTime();
            witch.displayClientMessage(Component.literal("Seu familiar está voltando do além... ("
                    + Math.max(0, (left + 19) / 20) + "s)"), true);
            return null;
        }
        Cat cat = findLoaded(witch.server, witch.getUUID());
        if (cat == null || !inReach(cat, witch)) {
            witch.displayClientMessage(Component.literal("Seu familiar está longe demais para ouvir você."), true);
            return null;
        }
        return cat;
    }

    @Nullable
    private static LivingEntity livingTarget(ServerPlayer witch, @Nullable UUID targetId) {
        Entity entity = targetId == null ? null : witch.serverLevel().getEntity(targetId);
        return entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator() ? living : null;
    }

    // --- Menu (segurando a skill 2) ---

    private static void openMenu(ServerPlayer witch, @Nullable UUID targetId) {
        if (!BruxaCoracao.isWitch(witch) || witch.isSpectator()) {
            return;
        }
        FamiliarData.Entry entry = FamiliarData.get(witch.server).get(witch.getUUID());
        byte status;
        byte flags = 0;
        Component catName = entry == null || entry.name().isEmpty()
                ? Component.literal("Seu familiar") : Component.literal(entry.name());
        Component targetName = Component.empty();
        int respawnSeconds = 0;

        if (entry == null) {
            status = FamiliarMenuPayload.STATUS_NONE;
        } else if (entry.isDead()) {
            status = FamiliarMenuPayload.STATUS_DEAD;
            long left = entry.respawnAt() - witch.server.overworld().getGameTime();
            respawnSeconds = (int) Math.max(0, (left + 19) / 20);
        } else {
            Cat cat = findLoaded(witch.server, witch.getUUID());
            if (cat != null && inReach(cat, witch)) {
                status = FamiliarMenuPayload.STATUS_NEARBY;
                catName = cat.getName();
                // O nome dado com etiqueta, para o menu mostrar quando o gato estiver longe ou morto
                FamiliarData.get(witch.server).rename(witch.getUUID(), customName(cat));
                if (isPassive(cat)) {
                    flags |= FamiliarMenuPayload.FLAG_PASSIVE;
                }
                if (cat.isOrderedToSit()) {
                    flags |= FamiliarMenuPayload.FLAG_SITTING;
                }
            } else {
                status = FamiliarMenuPayload.STATUS_FAR;
            }
        }

        LivingEntity target = livingTarget(witch, targetId);
        if (target != null) {
            MENU_TARGETS.put(witch.getUUID(), target.getUUID());
            flags |= FamiliarMenuPayload.FLAG_TARGET;
            if (MediadorAllies.isAlly(witch, target)) {
                flags |= FamiliarMenuPayload.FLAG_ALLY;
            }
            targetName = target.getName();
        } else {
            MENU_TARGETS.remove(witch.getUUID());
        }
        PacketDistributor.sendToPlayer(witch, new FamiliarMenuPayload(status, flags, catName, targetName, respawnSeconds));
    }

    // Quem está na mira da bruxa (até AIM_RANGE blocos, sem parede no meio), inimigo ou aliado, menos ela e o gato
    @Nullable
    private static LivingEntity aimedTarget(ServerPlayer witch, @Nullable Cat cat) {
        Vec3 eye = witch.getEyePosition();
        Vec3 look = witch.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(AIM_RANGE));
        HitResult wall = witch.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, witch));
        if (wall.getType() != HitResult.Type.MISS) {
            end = wall.getLocation();
        }
        AABB area = witch.getBoundingBox().expandTowards(look.scale(AIM_RANGE)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(witch, eye, end, area,
                entity -> entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()
                        && entity != cat && !(entity instanceof ArmorStand),
                eye.distanceToSqr(end));
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    // Uma ordem do menu (FamiliarCommandPayload)
    public static void order(ServerPlayer witch, byte order) {
        if (!BruxaCoracao.isWitch(witch) || witch.isSpectator()) {
            return;
        }
        Cat cat = reachableCat(witch);
        if (cat == null) {
            return;
        }
        NEXT_IS_CALL.remove(witch.getUUID());
        switch (order) {
            case ORDER_ATTACK -> {
                LivingEntity target = livingTarget(witch, MENU_TARGETS.get(witch.getUUID()));
                if (target == null) {
                    witch.displayClientMessage(Component.literal("O alvo escapou."), true);
                } else if (MediadorAllies.isAlly(witch, target)) {
                    guard(witch, cat, target);
                } else {
                    attack(witch, cat, target);
                }
            }
            case ORDER_PROTECT -> {
                setPassive(cat, false);
                GUARDED.remove(cat.getUUID());
                standUp(cat);
                say(witch, cat, " vai te seguir e te proteger.");
                cat.playSound(SoundEvents.CAT_AMBIENT, 1.0f, 1.0f);
            }
            case ORDER_PASSIVE -> {
                setPassive(cat, true);
                GUARDED.remove(cat.getUUID());
                calmDown(cat);
                standUp(cat);
                say(witch, cat, " vai só te seguir, sem lutar.");
                cat.playSound(SoundEvents.CAT_PURR, 1.0f, 1.0f);
            }
            case ORDER_SIT -> {
                boolean sit = !cat.isOrderedToSit();
                GUARDED.remove(cat.getUUID());
                calmDown(cat);
                cat.setOrderedToSit(sit);
                cat.setInSittingPose(sit);
                cat.setJumping(false);
                cat.getNavigation().stop();
                say(witch, cat, sit ? " sentou." : " levantou.");
                cat.playSound(SoundEvents.CAT_AMBIENT, 1.0f, 1.2f);
            }
            case ORDER_CALL -> call(witch, cat);
            default -> {
            }
        }
    }

    // --- As ordens ---

    private static void attack(ServerPlayer witch, Cat cat, LivingEntity target) {
        if (!wantsToAttack(cat, target, witch) || cat.distanceToSqr(target) > ORDER_RANGE * ORDER_RANGE) {
            witch.displayClientMessage(cat.getName().copy().append(" não pode atacar ").append(target.getName())
                    .append(".").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        standUp(cat);
        ORDERED_TARGETS.put(cat.getUUID(), target.getUUID());
        cat.setTarget(target);
        witch.displayClientMessage(cat.getName().copy().append(" parte para cima de ").append(target.getName())
                .append("!").withStyle(ChatFormatting.LIGHT_PURPLE), true);
        cat.playSound(SoundEvents.CAT_HISS, 1.0f, 1.0f);
    }

    // Protege um aliado: segue ele (no lugar da bruxa) e ataca quem o machuca e quem ele ataca. Proteger é lutar, então
    // sai do modo passivo. Acaba se o aliado morrer, sair ou trocar de dimensão, ou com outra ordem (menos Atacar).
    private static void guard(ServerPlayer witch, Cat cat, LivingEntity ally) {
        if (ally == witch) {
            follow(witch, cat);
            return;
        }
        setPassive(cat, false);
        standUp(cat);
        calmDown(cat);
        GUARDED.put(cat.getUUID(), ally.getUUID());
        witch.displayClientMessage(cat.getName().copy().append(" vai proteger ").append(ally.getName())
                .append(".").withStyle(ChatFormatting.LIGHT_PURPLE), true);
        cat.playSound(SoundEvents.CAT_AMBIENT, 1.0f, 0.9f);
    }

    // Volta a seguir a bruxa (no modo em que estava: protegendo ou passivo)
    private static void follow(ServerPlayer witch, Cat cat) {
        GUARDED.remove(cat.getUUID());
        standUp(cat);
        calmDown(cat);
        say(witch, cat, " está te seguindo.");
        cat.playSound(SoundEvents.CAT_AMBIENT, 1.0f, 1.0f);
    }

    private static void call(ServerPlayer witch, Cat cat) {
        GUARDED.remove(cat.getUUID());
        standUp(cat);
        calmDown(cat);
        if (cat.level() == witch.level() && teleportNear(cat, witch)) {
            sparkle(cat);
        }
        cat.getNavigation().stop();
        say(witch, cat, " veio até você.");
    }

    private static void say(ServerPlayer witch, Cat cat, String text) {
        witch.displayClientMessage(cat.getName().copy().append(text).withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    // O aliado que o gato está protegendo, se ainda dá para proteger (vivo e no mesmo mundo)
    @Nullable
    private static LivingEntity guarded(Cat cat) {
        UUID id = GUARDED.get(cat.getUUID());
        if (id == null || !(cat.level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getEntity(id) instanceof LivingEntity ally && ally.isAlive() && !ally.isSpectator() ? ally : null;
    }

    // --- Pacto ---

    // LOWEST: depois de qualquer mod que cancele o domar
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTame(AnimalTameEvent event) {
        if (event.getAnimal() instanceof Cat cat && !cat.level().isClientSide()
                && event.getTamer() instanceof ServerPlayer witch && BruxaCoracao.isWitch(witch)
                && !isFamiliar(cat) && FamiliarData.get(witch.server).get(witch.getUUID()) == null) {
            PENDING_TAMES.put(cat, witch);
        }
    }

    private static void seal(Cat cat, ServerPlayer witch) {
        cat.getPersistentData().putUUID(KEY_OWNER, witch.getUUID());
        cat.getPersistentData().putBoolean(KEY_PASSIVE, false);
        FamiliarData.get(witch.server).bind(witch.getUUID(), cat.getUUID(), customName(cat));
        setUp(cat);
        sparkle(cat);
        cat.level().playSound(null, cat.getX(), cat.getY(), cat.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.NEUTRAL, 0.6f, 1.6f);
        witch.displayClientMessage(Component.literal("O pacto está selado: este gato agora é o seu familiar.")
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    private static void release(Cat cat) {
        cat.getPersistentData().remove(KEY_OWNER);
        cat.getPersistentData().remove(KEY_PASSIVE);
        removeBonuses(cat);
        LOADED.remove(cat);
        ORDERED_TARGETS.remove(cat.getUUID());
        GUARDED.remove(cat.getUUID());
    }

    public static boolean isFamiliar(Entity entity) {
        return entity instanceof Cat cat && cat.getPersistentData().hasUUID(KEY_OWNER);
    }

    @Nullable
    private static UUID ownerOf(Cat cat) {
        return cat.getPersistentData().hasUUID(KEY_OWNER) ? cat.getPersistentData().getUUID(KEY_OWNER) : null;
    }

    private static boolean isPassive(Cat cat) {
        return cat.getPersistentData().getBoolean(KEY_PASSIVE);
    }

    private static void setPassive(Cat cat, boolean passive) {
        cat.getPersistentData().putBoolean(KEY_PASSIVE, passive);
    }

    private static String customName(Cat cat) {
        return cat.hasCustomName() && cat.getCustomName() != null ? cat.getCustomName().getString() : "";
    }

    // Calico, os bônus e a IA de luta. Uma vez por gato carregado (o mesmo gato em outra dimensão é outro objeto)
    private static void setUp(Cat cat) {
        BuiltInRegistries.CAT_VARIANT.getHolder(CatVariant.CALICO).ifPresent(cat::setVariant);
        AttributeInstance damage = cat.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.addOrUpdateTransientModifier(new AttributeModifier(DAMAGE_ID, DAMAGE_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        AttributeInstance speed = cat.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_ID, SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        if (LOADED.add(cat)) {
            // Na frente do seguir o dono (6) e de ir atrás de comida (4), como no lobo; sentado ele não sai do lugar
            cat.goalSelector.addGoal(3, new MeleeAttackGoal(cat, ATTACK_SPEED, true));
            // Protegendo um aliado, fica com ele no lugar de seguir a bruxa (6)
            cat.goalSelector.addGoal(5, new FollowGuardedGoal(cat));
            cat.targetSelector.addGoal(1, new DefendOwnerGoal(cat));
            cat.targetSelector.addGoal(1, new DefendGuardedGoal(cat));
            cat.targetSelector.addGoal(2, new AssistOwnerGoal(cat));
            cat.targetSelector.addGoal(2, new AssistGuardedGoal(cat));
            cat.targetSelector.addGoal(3, new RetaliateGoal(cat));
        }
    }

    private static void removeBonuses(Cat cat) {
        AttributeInstance damage = cat.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.removeModifier(DAMAGE_ID);
        }
        AttributeInstance speed = cat.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_ID);
        }
    }

    @Nullable
    private static Cat findLoaded(MinecraftServer server, UUID owner) {
        FamiliarData.Entry entry = FamiliarData.get(server).get(owner);
        if (entry == null || entry.isDead()) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(entry.cat()) instanceof Cat cat && cat.isAlive()) {
                return cat;
            }
        }
        return null;
    }

    private static boolean inReach(Cat cat, ServerPlayer witch) {
        return cat.level() == witch.level() && cat.distanceToSqr(witch) <= ORDER_RANGE * ORDER_RANGE;
    }

    private static void standUp(Cat cat) {
        cat.setOrderedToSit(false);
        cat.setInSittingPose(false);
    }

    private static void calmDown(Cat cat) {
        ORDERED_TARGETS.remove(cat.getUUID());
        cat.setTarget(null);
    }

    // Igual ao Wolf.wantsToAttack, com os aliados da bruxa (time do FTB Teams, os bichos e invocações dela e deles)
    private static boolean wantsToAttack(Cat cat, @Nullable LivingEntity target, @Nullable LivingEntity owner) {
        if (target == null || target == cat || target instanceof ArmorStand) {
            return false;
        }
        if (owner == null) {
            return true;
        }
        if (target == owner || target instanceof TamableAnimal pet && pet.isOwnedBy(owner)) {
            return false;
        }
        if (owner instanceof ServerPlayer witch && MediadorAllies.isAlly(witch, target)) {
            return false;
        }
        return !(target instanceof Player player) || !(owner instanceof Player ownerPlayer) || ownerPlayer.canHarmPlayer(player);
    }

    private static boolean protecting(Cat cat) {
        return !isPassive(cat) && !cat.isOrderedToSit();
    }

    // --- Eventos ---

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Cat cat) || !isFamiliar(cat)) {
            return;
        }
        MinecraftServer server = cat.getServer();
        UUID owner = ownerOf(cat);
        FamiliarData.Entry entry = server == null || owner == null ? null : FamiliarData.get(server).get(owner);
        if (entry == null || entry.isDead() || !entry.cat().equals(cat.getUUID())) {
            // Pacto desfeito por um admin (ou sobra de um gato antigo): vira um gato normal
            release(cat);
            return;
        }
        if (entry.asleep()) {
            // A dona trocou de origem com ele longe: ele some agora que carregou
            PENDING_STASH.add(cat);
            return;
        }
        setUp(cat);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Cat cat) {
            LOADED.remove(cat);
        }
    }

    // LOWEST: um totem (ou outro mod) pode ter cancelado a morte antes
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Cat cat) || cat.level().isClientSide() || !isFamiliar(cat)) {
            return;
        }
        MinecraftServer server = cat.getServer();
        UUID owner = ownerOf(cat);
        FamiliarData data = server == null || owner == null ? null : FamiliarData.get(server);
        FamiliarData.Entry entry = data == null ? null : data.get(owner);
        if (entry == null || entry.isDead() || !entry.cat().equals(cat.getUUID())) {
            return;
        }
        data.died(owner, body(cat), customName(cat), server.overworld().getGameTime() + RESPAWN_TICKS);
        LOADED.remove(cat);
        ORDERED_TARGETS.remove(cat.getUUID());
        GUARDED.remove(cat.getUUID());
        ServerPlayer witch = server.getPlayerList().getPlayer(owner);
        if (witch != null) {
            witch.displayClientMessage(cat.getName().copy().append(" caiu... mas o pacto o trará de volta em 1 minuto.")
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
    }

    // O gato como ele estava (nome, coleira, dono, a marca de familiar), sem o que é da morte ou do lugar onde morreu.
    // Sem UUID: o gato que volta é um novo, com outro UUID.
    private static CompoundTag body(Cat cat) {
        CompoundTag tag = cat.saveWithoutId(new CompoundTag());
        for (String key : List.of("UUID", "Pos", "Motion", "Rotation", "FallDistance", "Fire", "Air", "OnGround",
                "PortalCooldown", "DeathTime", "HurtTime", "HurtByTimestamp", "AbsorptionAmount", "active_effects",
                "FallFlying", "SleepingX", "SleepingY", "SleepingZ", "Brain", "leash", "Leash", "Passengers",
                "Sitting", "ArmorItems", "HandItems")) {
            tag.remove(key);
        }
        return tag;
    }

    private static void respawn(ServerPlayer witch, FamiliarData data, FamiliarData.Entry entry) {
        ServerLevel level = witch.serverLevel();
        Cat cat = EntityType.CAT.create(level);
        CompoundTag body = entry.body();
        if (cat == null || body == null) {
            return;
        }
        cat.load(body);
        cat.setHealth(cat.getMaxHealth());
        standUp(cat);
        cat.moveTo(witch.getX(), witch.getY(), witch.getZ(), level.random.nextFloat() * 360.0f, 0.0f);
        teleportNear(cat, witch);
        // Antes de entrar no mundo, para o onEntityJoin já reconhecer o gato novo
        data.revived(witch.getUUID(), cat.getUUID());
        if (!level.addFreshEntity(cat)) {
            data.died(witch.getUUID(), body, entry.name(), level.getServer().overworld().getGameTime() + RETRY_TICKS);
            return;
        }
        sparkle(cat);
        level.playSound(null, cat.getX(), cat.getY(), cat.getZ(), SoundEvents.CAT_AMBIENT, SoundSource.NEUTRAL, 1.0f, 1.0f);
        level.playSound(null, cat.getX(), cat.getY(), cat.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.2f, 0.8f);
        witch.displayClientMessage(cat.getName().copy().append(" voltou para o seu lado.")
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    // A dona deixou de ser a Bruxa Coração (trocou de origem): o pacto adormece e o gato carregado some. Um gato morto
    // segue guardado como está, e um longe some quando carregar (onEntityJoin).
    private static void putToSleep(MinecraftServer server, FamiliarData data, UUID owner, FamiliarData.Entry entry,
                                   ServerPlayer witch) {
        if (!witch.isAlive() || witch.tickCount < ORIGIN_GRACE_TICKS) {
            return;
        }
        data.setAsleep(owner, true);
        Cat cat = findLoaded(server, owner);
        if (cat != null) {
            stash(cat, data, owner);
        }
    }

    // Guarda o gato como na morte (o corpo, com a volta liberada na hora: ela só espera a dona voltar a ser a Bruxa) e o
    // tira do mundo
    private static void stash(Cat cat, FamiliarData data, UUID owner) {
        data.died(owner, body(cat), customName(cat), 0L);
        LOADED.remove(cat);
        ORDERED_TARGETS.remove(cat.getUUID());
        GUARDED.remove(cat.getUUID());
        vanish(cat);
        MinecraftServer server = cat.getServer();
        ServerPlayer witch = server == null ? null : server.getPlayerList().getPlayer(owner);
        if (witch != null) {
            witch.displayClientMessage(cat.getName().copy()
                    .append(" sumiu: sem a magia da Bruxa Coração, o pacto adormece até você voltar a ser ela.")
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
        cat.discard();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!PENDING_TAMES.isEmpty()) {
            PENDING_TAMES.forEach((cat, witch) -> {
                if (cat.isAlive() && cat.isTame() && cat.isOwnedBy(witch) && !witch.hasDisconnected()
                        && FamiliarData.get(witch.server).get(witch.getUUID()) == null) {
                    seal(cat, witch);
                }
            });
            PENDING_TAMES.clear();
        }

        MinecraftServer server = event.getServer();
        if (!PENDING_STASH.isEmpty()) {
            FamiliarData data = FamiliarData.get(server);
            for (Cat cat : List.copyOf(PENDING_STASH)) {
                UUID owner = ownerOf(cat);
                FamiliarData.Entry entry = owner == null ? null : data.get(owner);
                if (!cat.isRemoved() && cat.isAlive() && entry != null && entry.asleep() && !entry.isDead()
                        && entry.cat().equals(cat.getUUID())) {
                    stash(cat, data, owner);
                }
            }
            PENDING_STASH.clear();
        }

        tickPresses(server);
        if (server.getTickCount() % 20 == 0) {
            FamiliarData data = FamiliarData.get(server);
            long now = server.overworld().getGameTime();
            for (Map.Entry<UUID, FamiliarData.Entry> item : List.copyOf(data.entries().entrySet())) {
                UUID owner = item.getKey();
                FamiliarData.Entry entry = item.getValue();
                ServerPlayer witch = server.getPlayerList().getPlayer(owner);
                if (witch == null) {
                    continue;
                }
                if (!BruxaCoracao.isWitch(witch)) {
                    putToSleep(server, data, owner, entry, witch);
                    continue;
                }
                if (entry.asleep()) {
                    // Voltou a ser a Bruxa: o gato guardado volta logo abaixo, como na volta da morte
                    data.setAsleep(owner, false);
                }
                if (entry.isDead() && now >= entry.respawnAt() && witch.isAlive() && !witch.isSpectator()) {
                    respawn(witch, data, entry);
                }
            }
        }

        if (server.getTickCount() % 5 == 0 && !LOADED.isEmpty()) {
            for (Cat cat : List.copyOf(LOADED)) {
                if (cat.isRemoved() || !cat.isAlive()) {
                    LOADED.remove(cat);
                    continue;
                }
                // O aliado protegido morreu, saiu ou foi para outro mundo: volta para a bruxa
                if (GUARDED.containsKey(cat.getUUID()) && guarded(cat) == null) {
                    GUARDED.remove(cat.getUUID());
                    if (cat.getOwner() instanceof ServerPlayer witch) {
                        say(witch, cat, " voltou a te seguir.");
                    }
                }
                LivingEntity target = cat.getTarget();
                if (target == null) {
                    ORDERED_TARGETS.remove(cat.getUUID());
                    continue;
                }
                boolean ordered = target.getUUID().equals(ORDERED_TARGETS.get(cat.getUUID()));
                if (!target.isAlive() || !wantsToAttack(cat, target, cat.getOwner())
                        || (!ordered && !protecting(cat)) || cat.isOrderedToSit()) {
                    calmDown(cat);
                }
            }
        }
    }

    // Nunca mira a bruxa nem os aliados dela, venha o alvo de onde vier
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Cat cat && !cat.level().isClientSide() && isFamiliar(cat)
                && event.getNewAboutToBeSetTarget() != null
                && !wantsToAttack(cat, event.getNewAboutToBeSetTarget(), cat.getOwner())) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    // O relógio acima da fome: com o gato morto, o minuto até ele voltar (as ordens não funcionam nesse tempo); com ele
    // vivo, nada
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer witch)) {
            return;
        }
        boolean show = BruxaCoracao.isWitch(witch);
        long respawnAt = 0L;
        if (show) {
            FamiliarData.Entry entry = FamiliarData.get(witch.server).get(witch.getUUID());
            if (entry != null && entry.isDead()) {
                respawnAt = entry.respawnAt();
            }
        }
        SkillClocks.sync(witch, SkillClock.FAMILIAR, show, 0L, 0, 0L, 0, respawnAt, RESPAWN_TICKS);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        MENU_TARGETS.remove(event.getEntity().getUUID());
        PRESSES.remove(event.getEntity().getUUID());
        LAST_PRESS.remove(event.getEntity().getUUID());
        NEXT_IS_CALL.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING_TAMES.clear();
        LOADED.clear();
        PENDING_STASH.clear();
        MENU_TARGETS.clear();
        ORDERED_TARGETS.clear();
        GUARDED.clear();
        PRESSES.clear();
        LAST_PRESS.clear();
        NEXT_IS_CALL.clear();
    }

    // --- Ajudas ---

    private static void sparkle(Cat cat) {
        if (cat.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.WITCH, cat.getX(), cat.getY() + 0.4, cat.getZ(), 20, 0.3, 0.3, 0.3, 0.05);
            level.sendParticles(ParticleTypes.HEART, cat.getX(), cat.getY() + 0.8, cat.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
        }
    }

    // O gato se desfaz em fumaça de bruxa
    private static void vanish(Cat cat) {
        if (cat.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.WITCH, cat.getX(), cat.getY() + 0.4, cat.getZ(), 25, 0.3, 0.3, 0.3, 0.05);
            level.sendParticles(ParticleTypes.POOF, cat.getX(), cat.getY() + 0.3, cat.getZ(), 8, 0.2, 0.2, 0.2, 0.02);
            level.playSound(null, cat.getX(), cat.getY(), cat.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                    SoundSource.NEUTRAL, 0.8f, 1.2f);
        }
    }

    // TamableAnimal.teleportToAroundBlockPos: 10 tentativas num anel de 2 a 3 blocos em volta da bruxa (ou do aliado)
    private static boolean teleportNear(Cat cat, Entity anchor) {
        BlockPos center = anchor.blockPosition();
        RandomSource random = cat.getRandom();
        for (int i = 0; i < 10; i++) {
            int dx = random.nextIntBetweenInclusive(-3, 3);
            int dz = random.nextIntBetweenInclusive(-3, 3);
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) {
                continue;
            }
            BlockPos pos = center.offset(dx, random.nextIntBetweenInclusive(-1, 1), dz);
            if (WalkNodeEvaluator.getPathTypeStatic(cat, pos) == PathType.WALKABLE
                    && cat.level().noCollision(cat, cat.getBoundingBox().move(Vec3.atBottomCenterOf(pos).subtract(cat.position())))) {
                cat.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, cat.getYRot(), cat.getXRot());
                return true;
            }
        }
        cat.moveTo(anchor.getX(), anchor.getY(), anchor.getZ(), cat.getYRot(), cat.getXRot());
        return true;
    }

    // --- IA de luta (as do lobo, só no modo Proteger e em pé, e sem os aliados da bruxa) ---

    // Ataca quem machucou a bruxa
    private static class DefendOwnerGoal extends OwnerHurtByTargetGoal {
        private final Cat cat;

        DefendOwnerGoal(Cat cat) {
            super(cat);
            this.cat = cat;
        }

        @Override
        public boolean canUse() {
            LivingEntity owner = cat.getOwner();
            return protecting(cat) && super.canUse() && owner != null
                    && wantsToAttack(cat, owner.getLastHurtByMob(), owner);
        }
    }

    // Ataca quem a bruxa atacou
    private static class AssistOwnerGoal extends OwnerHurtTargetGoal {
        private final Cat cat;

        AssistOwnerGoal(Cat cat) {
            super(cat);
            this.cat = cat;
        }

        @Override
        public boolean canUse() {
            LivingEntity owner = cat.getOwner();
            return protecting(cat) && super.canUse() && owner != null
                    && wantsToAttack(cat, owner.getLastHurtMob(), owner);
        }
    }

    // Revida quem o machucou
    private static class RetaliateGoal extends HurtByTargetGoal {
        private final Cat cat;

        RetaliateGoal(Cat cat) {
            super(cat);
            this.cat = cat;
        }

        @Override
        public boolean canUse() {
            return protecting(cat) && super.canUse() && wantsToAttack(cat, cat.getLastHurtByMob(), cat.getOwner());
        }
    }

    // --- Protegendo um aliado (toque da skill 2 mirando num aliado) ---

    // Ataca quem machucou o aliado (golpes de antes da ordem não contam)
    private static class DefendGuardedGoal extends TargetGoal {
        private final Cat cat;
        private UUID allyId;
        private int timestamp;
        private LivingEntity attacker;

        DefendGuardedGoal(Cat cat) {
            super(cat, false);
            this.cat = cat;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity ally = guarded(cat);
            if (ally == null || !protecting(cat)) {
                return false;
            }
            if (!ally.getUUID().equals(allyId)) {
                allyId = ally.getUUID();
                timestamp = ally.getLastHurtByMobTimestamp();
                return false;
            }
            attacker = ally.getLastHurtByMob();
            return ally.getLastHurtByMobTimestamp() != timestamp
                    && this.canAttack(attacker, TargetingConditions.DEFAULT)
                    && wantsToAttack(cat, attacker, cat.getOwner());
        }

        @Override
        public void start() {
            this.mob.setTarget(attacker);
            LivingEntity ally = guarded(cat);
            if (ally != null) {
                timestamp = ally.getLastHurtByMobTimestamp();
            }
            super.start();
        }
    }

    // Ataca quem o aliado atacou
    private static class AssistGuardedGoal extends TargetGoal {
        private final Cat cat;
        private UUID allyId;
        private int timestamp;
        private LivingEntity victim;

        AssistGuardedGoal(Cat cat) {
            super(cat, false);
            this.cat = cat;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity ally = guarded(cat);
            if (ally == null || !protecting(cat)) {
                return false;
            }
            if (!ally.getUUID().equals(allyId)) {
                allyId = ally.getUUID();
                timestamp = ally.getLastHurtMobTimestamp();
                return false;
            }
            victim = ally.getLastHurtMob();
            return ally.getLastHurtMobTimestamp() != timestamp
                    && this.canAttack(victim, TargetingConditions.DEFAULT)
                    && wantsToAttack(cat, victim, cat.getOwner());
        }

        @Override
        public void start() {
            this.mob.setTarget(victim);
            LivingEntity ally = guarded(cat);
            if (ally != null) {
                timestamp = ally.getLastHurtMobTimestamp();
            }
            super.start();
        }
    }

    // Fica com o aliado no lugar de seguir a bruxa: anda até ele, para a GUARD_STAY blocos e teleporta para perto dele
    // a partir de GUARD_TELEPORT. Ocupa o movimento o tempo todo em que protege (fora das lutas), para o seguir o dono
    // do vanilla não puxar o gato de volta para a bruxa.
    private static class FollowGuardedGoal extends Goal {
        private final Cat cat;
        private int timeToRecalcPath;

        FollowGuardedGoal(Cat cat) {
            this.cat = cat;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = cat.getTarget();
            return guarded(cat) != null && !cat.isOrderedToSit() && !cat.isPassenger() && !cat.isLeashed()
                    && (target == null || !target.isAlive());
        }

        @Override
        public void start() {
            this.timeToRecalcPath = 0;
        }

        @Override
        public void stop() {
            cat.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity ally = guarded(cat);
            if (ally == null) {
                return;
            }
            double distance = cat.distanceToSqr(ally);
            if (distance < GUARD_TELEPORT * GUARD_TELEPORT) {
                cat.getLookControl().setLookAt(ally, 10.0f, cat.getMaxHeadXRot());
            }
            if (--this.timeToRecalcPath > 0) {
                return;
            }
            this.timeToRecalcPath = this.adjustedTickDelay(10);
            if (distance >= GUARD_TELEPORT * GUARD_TELEPORT) {
                teleportNear(cat, ally);
                cat.getNavigation().stop();
            } else if (distance > GUARD_STAY * GUARD_STAY) {
                cat.getNavigation().moveTo(ally, 1.0);
            } else {
                cat.getNavigation().stop();
            }
        }
    }
}
