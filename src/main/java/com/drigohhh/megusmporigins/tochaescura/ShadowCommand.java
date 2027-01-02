package com.drigohhh.megusmporigins.tochaescura;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inacabado.ParadoxHeart;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.tochaescura.TochaEscuraRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Aim;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Comando da Tocha (tecla 2 da Tocha Escura e sua Fome; /megusmp_origins_torch_command): só em quem está com a Marca
// dele (a tocha apagou, DarkTorch), mirando até RANGE blocos. A tecla decide pelo tempo segurada (como o Poltergeist;
// o pacote SkillKeyPayload chega antes da ativação):
// - Toque: o pacto. O corpo físico dele passa para o marcado: metade de todo dano que ele levar (depois da armadura) e
//   metade da fome vão para o marcado. Ele vira uma sombra preta translúcida (DarkTorchClient), e o marcado brilha em
//   roxo só para ele. No sol a sombra pega fogo como um zumbi, e o fogo fica só com ele. Não tem limite de tempo:
//   acaba se passarem de RANGE blocos um do outro, se o marcado morrer, sair do jogo ou perder a Marca, ou com outro
//   toque sem mirar ninguém (ou no mesmo marcado). Tocar mirando outro marcado troca o receptáculo (o rodízio).
// - Segurar: ele entra na sombra do marcado (o mirado, ou o do pacto se não mirar ninguém): monta nele invisível, sem
//   ser desenhado, sem levar dano e sem mobs o notarem, protegido do sol, sem atacar, quebrar, colocar nem usar nada.
//   O Shift não tira (as teclas de skill usam o Shift). O Espaço drena o marcado: DRAIN_FOOD de fome e até
//   DRAIN_SATURATION de saturação passam para ele, com meio coração de dano, no máximo a cada 5s; na 3ª drenagem
//   seguida, o marcado ganha um debuff aleatório por 10s. O Espaço chega como um pulo: o servidor o mantém "no chão"
//   e percebe o LivingJumpEvent, como o pulinho do coração do Pinóquio. Um toque na tecla sai (volta ao pacto, sem
//   recarga). Se o marcado ficar pegando fogo por mais de 2s, ele é expulso e só entra de novo 90s depois.
// - Recarga de 45s quando o pacto acaba, salva com o jogador. O relógio (SkillClock.TORCH_COMMAND) fica cheio enquanto
//   o pacto durar e depois mostra a recarga.
// Começar o pacto, trocar de receptáculo e entrar na sombra seguem as regras de luz (ShadowBody.canActivate); sair da
// sombra e recolher a sombra, não.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ShadowCommand {
    public static final int NORMAL = 0;
    public static final int PACT = 1;
    public static final int HIDDEN = 2;

    private static final double RANGE = 32.0;
    private static final int HOLD_TICKS = 10;
    private static final float SHARE = 0.5f;
    public static final int COOLDOWN_TICKS = 45 * 20;
    private static final int HIDE_LOCK_TICKS = 90 * 20;
    private static final int EXPEL_FIRE_TICKS = 2 * 20;
    private static final int DRAIN_INTERVAL = 5 * 20;
    private static final int DRAIN_FOOD = 3;
    private static final float DRAIN_SATURATION = 3.0f;
    private static final float DRAIN_DAMAGE = 1.0f;
    private static final int DRAIN_STREAK = 3;
    // Uma drenagem conta como seguida se vier até este tempo depois da anterior
    private static final int DRAIN_STREAK_WINDOW = 8 * 20;
    private static final int DEBUFF_TICKS = 10 * 20;
    private static final int SUN_FIRE_SECONDS = 8;
    // O pacto não tem fim: o relógio fica cheio (uma volta longa que quase não anda)
    private static final int CLOCK_ACTIVE_TICKS = 60 * 60 * 20;
    private static final List<Holder<MobEffect>> DEBUFFS = List.of(MobEffects.WEAKNESS, MobEffects.MOVEMENT_SLOWDOWN,
            MobEffects.HUNGER, MobEffects.DIG_SLOWDOWN, MobEffects.BLINDNESS, MobEffects.POISON);
    private static final ResourceLocation STATE_ID = MeguSMPOrigins.id("shadow_state");
    private static final PrivateGlowTracker GLOW = new PrivateGlowTracker("megusmp_origins_shadow_pact",
            ChatFormatting.DARK_PURPLE);

    private static final class Link {
        UUID target;
        boolean hidden;
        int burnTicks;
        long lastDrain = -1L;
        int streak;
        float lastExhaustion = -1.0f;
        // A mensagem de dentro da sombra sai depois do aviso vanilla de "Shift para descer" (que não vale aqui)
        long announceAt;
        long clockEnd;

        Link(UUID target, long now) {
            this.target = target;
            this.clockEnd = now + CLOCK_ACTIVE_TICKS;
        }
    }

    // Só no servidor: o pacto de cada usuário, quem está segurando a tecla (desde quando) e as descidas que nós mesmos
    // fazemos (o Shift é cancelado, elas não)
    private static final Map<UUID, Link> LINKS = PlayerMemory.untilLogout();
    private static final Map<UUID, Long> PENDING = PlayerMemory.untilLogout();
    private static final Set<UUID> LEAVING = new HashSet<>();
    // Expulso pelo fogo: quando pode entrar na sombra de novo
    private static final Cooldowns HIDE_LOCK = new Cooldowns();

    private ShadowCommand() {}

    // ===== API =====

    // Vale nos dois lados: o atributo é sincronizado
    public static int shadowState(Player player) {
        return player.getAttributes().hasAttribute(TochaEscuraRegistry.SHADOW_STATE)
                ? (int) Math.round(player.getAttributeValue(TochaEscuraRegistry.SHADOW_STATE)) : NORMAL;
    }

    public static boolean isHidden(Player player) {
        return shadowState(player) == HIDDEN;
    }

    // Este jogador é o receptáculo de alguém (o pacto ou a sombra)
    public static boolean isVessel(ServerPlayer victim) {
        for (Link link : LINKS.values()) {
            if (link.target.equals(victim.getUUID())) {
                return true;
            }
        }
        return false;
    }

    public static boolean isVesselOf(ServerPlayer victim, ServerPlayer owner) {
        Link link = LINKS.get(owner.getUUID());
        return link != null && link.target.equals(victim.getUUID());
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_torch_command")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!ShadowBody.isDarkTorch(player) || !SkillClocks.freshPress(player, SkillClock.TORCH_COMMAND)
                || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        UUID id = player.getUUID();
        Link link = LINKS.get(id);
        if (link != null && link.hidden) {
            leaveShadow(player, link);
            player.displayClientMessage(Component.literal("Você saiu da sombra").withStyle(ChatFormatting.DARK_PURPLE), true);
            return;
        }
        if (PENDING.containsKey(id)) {
            return;
        }
        // Já soltou antes de a ativação chegar: um toque
        if (!SkillKeyPayload.isHeld(player)) {
            tap(player);
            return;
        }
        PENDING.put(id, player.level().getGameTime());
    }

    @Nullable
    private static ServerPlayer aimedMarked(ServerPlayer owner) {
        return Aim.player(owner, RANGE, player -> DarkTorch.isMarkedBy(player, owner));
    }

    private static void tap(ServerPlayer player) {
        Link link = LINKS.get(player.getUUID());
        ServerPlayer target = aimedMarked(player);
        if (target == null || (link != null && link.target.equals(target.getUUID()))) {
            if (link != null) {
                endPact(player, link, "Você recolheu a sua sombra");
            } else {
                player.displayClientMessage(Component.literal("Mire em alguém com a sua Marca").withStyle(ChatFormatting.GRAY), true);
            }
            return;
        }
        if (!ShadowBody.canActivate(player) || (link == null && SkillClocks.refuseIfCooling(player,
                player.getData(TochaEscuraRegistry.COMMAND_COOLDOWN_END), 0, "Comando da Tocha"))) {
            return;
        }
        startPact(player, target);
    }

    private static void hold(ServerPlayer player) {
        Link link = LINKS.get(player.getUUID());
        ServerPlayer target = aimedMarked(player);
        if (target == null && link != null) {
            ServerPlayer current = player.server.getPlayerList().getPlayer(link.target);
            if (current != null && current.level() == player.level() && current.distanceToSqr(player) <= RANGE * RANGE) {
                target = current;
            }
        }
        if (target == null) {
            player.displayClientMessage(Component.literal("Mire em alguém com a sua Marca").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!ShadowBody.canActivate(player) || (link == null && SkillClocks.refuseIfCooling(player,
                player.getData(TochaEscuraRegistry.COMMAND_COOLDOWN_END), 0, "Comando da Tocha"))) {
            return;
        }
        long locked = HIDE_LOCK.remaining(player);
        if (locked > 0) {
            player.displayClientMessage(Component.literal("A sombra só te aceita de novo em " + (locked + 19) / 20 + "s")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (link == null || !link.target.equals(target.getUUID())) {
            link = startPact(player, target);
        }
        enterShadow(player, link, target);
    }

    // ===== O pacto =====

    private static Link startPact(ServerPlayer owner, ServerPlayer target) {
        Link old = LINKS.get(owner.getUUID());
        if (old != null && old.hidden) {
            leaveShadow(owner, old);
        }
        Link link = new Link(target.getUUID(), owner.level().getGameTime());
        link.lastExhaustion = owner.getFoodData().getExhaustionLevel();
        LINKS.put(owner.getUUID(), link);
        setShadow(owner, PACT);
        GLOW.show(owner, List.of(target));
        ServerLevel level = owner.serverLevel();
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, 1.2f, 0.6f);
        level.sendParticles(ParticleTypes.SQUID_INK, owner.getX(), owner.getY() + owner.getBbHeight() * 0.5, owner.getZ(),
                20, 0.3, 0.5, 0.3, 0.02);
        owner.displayClientMessage(Component.literal("Seu corpo agora está em " + target.getGameProfile().getName())
                .withStyle(ChatFormatting.DARK_PURPLE), true);
        target.displayClientMessage(Component.literal("Uma sombra se prendeu a você").withStyle(ChatFormatting.DARK_GRAY), true);
        return link;
    }

    private static void endPact(ServerPlayer owner, Link link, @Nullable String message) {
        if (link.hidden) {
            dismount(owner);
        }
        LINKS.remove(owner.getUUID());
        setShadow(owner, NORMAL);
        GLOW.show(owner, List.of());
        owner.setData(TochaEscuraRegistry.COMMAND_COOLDOWN_END, owner.level().getGameTime() + COOLDOWN_TICKS);
        if (message != null) {
            owner.displayClientMessage(Component.literal(message).withStyle(ChatFormatting.DARK_PURPLE), true);
        }
    }

    private static void setShadow(ServerPlayer owner, int state) {
        Modifiers.setOrRemove(owner, TochaEscuraRegistry.SHADOW_STATE, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
    }

    private static DamageSource pactDamage(ServerPlayer owner) {
        return new DamageSource(owner.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(TochaEscuraRegistry.SHADOW_PACT), owner);
    }

    // Metade do dano que de fato entra (depois da invencibilidade, da armadura e da absorção) vai para o marcado. O fogo
    // fica com ele (a sombra queimando no sol é só dele), e não se dividem o que atravessa tudo (o void, /kill) nem o Dano
    // Existencial do Inacabado (ParadoxHeart), que não pode ser replicado
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer owner) || event.getNewDamage() <= 0.0f) {
            return;
        }
        Link link = LINKS.get(owner.getUUID());
        DamageSource source = event.getSource();
        if (link == null || source.is(TochaEscuraRegistry.SHADOW_PACT) || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(ParadoxHeart.EXISTENTIAL)) {
            return;
        }
        ServerPlayer target = owner.server.getPlayerList().getPlayer(link.target);
        if (target == null || !target.isAlive()) {
            return;
        }
        float share = event.getNewDamage() * SHARE;
        event.setNewDamage(event.getNewDamage() - share);
        target.hurt(pactDamage(owner), share);
    }

    // Metade do cansaço (a fome) que ele ganhou desde o último tick vai para o marcado
    private static void shareHunger(ServerPlayer owner, ServerPlayer target, Link link) {
        FoodData food = owner.getFoodData();
        float exhaustion = food.getExhaustionLevel();
        if (link.lastExhaustion >= 0.0f && exhaustion > link.lastExhaustion) {
            float share = (exhaustion - link.lastExhaustion) * SHARE;
            exhaustion -= share;
            food.setExhaustion(exhaustion);
            target.causeFoodExhaustion(share);
        }
        link.lastExhaustion = exhaustion;
    }

    // ===== A sombra do marcado =====

    private static void enterShadow(ServerPlayer owner, Link link, ServerPlayer target) {
        if (owner.isPassenger()) {
            dismount(owner);
        }
        if (!owner.startRiding(target, true)) {
            owner.displayClientMessage(Component.literal("A sombra dele não te aceita agora").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long now = owner.level().getGameTime();
        link.hidden = true;
        link.burnTicks = 0;
        link.announceAt = now + 2;
        setShadow(owner, HIDDEN);
        owner.setInvisible(true);
        owner.clearFire();
        owner.serverLevel().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, 1.0f, 0.4f);
    }

    private static void leaveShadow(ServerPlayer owner, Link link) {
        link.hidden = false;
        dismount(owner);
        setShadow(owner, PACT);
        owner.setInvisible(owner.hasEffect(MobEffects.INVISIBILITY));
    }

    private static void dismount(ServerPlayer owner) {
        LEAVING.add(owner.getUUID());
        try {
            owner.stopRiding();
        } finally {
            LEAVING.remove(owner.getUUID());
        }
        owner.setInvisible(owner.hasEffect(MobEffects.INVISIBILITY));
    }

    // O Shift não tira ninguém da sombra. Quando o marcado some (morreu, saiu do jogo), a descida vale
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isDismounting() || !(event.getEntityMounting() instanceof ServerPlayer owner)
                || !(event.getEntityBeingMounted() instanceof ServerPlayer target) || LEAVING.contains(owner.getUUID())) {
            return;
        }
        Link link = LINKS.get(owner.getUUID());
        if (link != null && link.hidden && link.target.equals(target.getUUID()) && owner.isShiftKeyDown()
                && target.isAlive() && !target.isRemoved() && !target.hasDisconnected()) {
            event.setCanceled(true);
        }
    }

    // O Espaço dentro da sombra: drena o marcado
    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer owner)) {
            return;
        }
        Link link = LINKS.get(owner.getUUID());
        if (link == null || !link.hidden) {
            return;
        }
        ServerPlayer target = owner.server.getPlayerList().getPlayer(link.target);
        long now = owner.level().getGameTime();
        if (target == null || (link.lastDrain >= 0L && now - link.lastDrain < DRAIN_INTERVAL)) {
            return;
        }
        FoodData from = target.getFoodData();
        FoodData to = owner.getFoodData();
        int food = Math.min(DRAIN_FOOD, from.getFoodLevel());
        float saturation = Math.min(DRAIN_SATURATION, from.getSaturationLevel());
        from.setFoodLevel(from.getFoodLevel() - food);
        from.setSaturation(Math.min(from.getSaturationLevel() - saturation, from.getFoodLevel()));
        to.setFoodLevel(Math.min(20, to.getFoodLevel() + food));
        to.setSaturation(Math.min(to.getFoodLevel(), to.getSaturationLevel() + saturation));
        target.hurt(pactDamage(owner), DRAIN_DAMAGE);
        link.streak = link.lastDrain >= 0L && now - link.lastDrain <= DRAIN_STREAK_WINDOW ? link.streak + 1 : 1;
        link.lastDrain = now;
        if (link.streak % DRAIN_STREAK == 0) {
            Holder<MobEffect> debuff = DEBUFFS.get(target.getRandom().nextInt(DEBUFFS.size()));
            target.addEffect(new MobEffectInstance(debuff, DEBUFF_TICKS, 0), owner);
        }
        ServerLevel level = target.serverLevel();
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GENERIC_DRINK,
                SoundSource.PLAYERS, 0.8f, 0.5f);
        level.sendParticles(ParticleTypes.SQUID_INK, target.getX(), target.getY() + target.getBbHeight() * 0.6,
                target.getZ(), 8, 0.25, 0.3, 0.25, 0.01);
    }

    // ===== Escondido: intocável e sem agir =====

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner && isHiddenHere(owner)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer owner && isHiddenHere(owner)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        cancelIfHidden(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfHidden(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        cancelIfHidden(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        cancelIfHidden(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        cancelIfHidden(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        cancelIfHidden(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        cancelIfHidden(event.getPlayer(), event);
    }

    private static void cancelIfHidden(Player player, ICancellableEvent event) {
        if (player instanceof ServerPlayer owner && isHiddenHere(owner)) {
            event.setCanceled(true);
        }
    }

    // Pelo estado do servidor (o atributo pode chegar um tick depois)
    private static boolean isHiddenHere(ServerPlayer owner) {
        Link link = LINKS.get(owner.getUUID());
        return link != null && link.hidden;
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (UUID id : List.copyOf(PENDING.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            long start = PENDING.get(id);
            if (player == null) {
                PENDING.remove(id);
            } else if (!SkillKeyPayload.isHeld(player)) {
                PENDING.remove(id);
                tap(player);
            } else if (player.level().getGameTime() - start >= HOLD_TICKS) {
                PENDING.remove(id);
                hold(player);
            }
        }
        for (Map.Entry<UUID, Link> entry : List.copyOf(LINKS.entrySet())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner != null) {
                tickLink(owner, entry.getValue());
            }
        }
    }

    private static void tickLink(ServerPlayer owner, Link link) {
        ServerPlayer target = owner.server.getPlayerList().getPlayer(link.target);
        long now = owner.level().getGameTime();
        if (target == null || !target.isAlive() || !DarkTorch.isMarkedBy(target, owner)) {
            endPact(owner, link, "O pacto se desfez");
            return;
        }
        if (!owner.isAlive() || owner.isSpectator() || !ShadowBody.isDarkTorch(owner)) {
            endPact(owner, link, null);
            return;
        }
        if (target.level() != owner.level() || (!link.hidden && target.distanceToSqr(owner) > RANGE * RANGE)) {
            endPact(owner, link, "Sua sombra se soltou de " + target.getGameProfile().getName());
            return;
        }
        if (link.hidden) {
            if (owner.getVehicle() != target) {
                // Algo o tirou de lá (o vanilla desmontou): volta ao pacto
                link.hidden = false;
                setShadow(owner, PACT);
                owner.setInvisible(owner.hasEffect(MobEffects.INVISIBILITY));
            } else {
                tickHidden(owner, target, link, now);
            }
        } else if (ShadowBody.inSun(owner) && owner.getRemainingFireTicks() < 20) {
            // A sombra do lado de fora queima no sol como um zumbi
            owner.igniteForSeconds(SUN_FIRE_SECONDS);
        }
        shareHunger(owner, target, link);
        if (now % 20 == 0) {
            GLOW.show(owner, List.of(target));
        }
        GLOW.tick(owner, now);
    }

    private static void tickHidden(ServerPlayer owner, ServerPlayer target, Link link, long now) {
        // O Espaço chega como um pulo: "no chão", o vanilla o transforma no LivingJumpEvent (onJump)
        owner.setOnGround(true);
        // A invisibilidade some quando os efeitos mudam (o vanilla a recalcula): fica ligada
        owner.setInvisible(true);
        owner.clearFire();
        if (link.announceAt != 0L && now >= link.announceAt) {
            link.announceAt = 0L;
            owner.displayClientMessage(Component.literal("Na sombra de " + target.getGameProfile().getName()
                    + " · Espaço drena").withStyle(ChatFormatting.DARK_PURPLE), true);
        }
        link.burnTicks = target.isOnFire() ? link.burnTicks + 1 : 0;
        if (link.burnTicks > EXPEL_FIRE_TICKS) {
            leaveShadow(owner, link);
            HIDE_LOCK.start(owner, HIDE_LOCK_TICKS);
            owner.displayClientMessage(Component.literal("O fogo te expulsou da sombra").withStyle(ChatFormatting.GOLD), true);
            return;
        }
        // Quem já estava atrás dele perde o alvo
        if (now % 20 == 0) {
            for (Mob mob : owner.serverLevel().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(32.0),
                    mob -> mob.getTarget() == owner)) {
                mob.setTarget(null);
            }
        }
    }

    // ===== Morte e saída =====

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) {
            Link link = LINKS.get(owner.getUUID());
            if (link != null) {
                endPact(owner, link, null);
            }
        }
    }

    // HIGH: antes de o PlayerMemory esquecer o pacto
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) {
            Link link = LINKS.get(owner.getUUID());
            if (link != null) {
                endPact(owner, link, null);
            }
            GLOW.forget(owner.getUUID());
        }
    }

    // ===== O relógio =====

    public static void syncClock(ServerPlayer player) {
        Link link = LINKS.get(player.getUUID());
        long activeEnd = 0L;
        if (link != null) {
            long now = player.level().getGameTime();
            if (link.clockEnd <= now) {
                link.clockEnd = now + CLOCK_ACTIVE_TICKS;
            }
            activeEnd = link.clockEnd;
        }
        SkillClocks.sync(player, SkillClock.TORCH_COMMAND, ShadowBody.isDarkTorch(player), activeEnd, CLOCK_ACTIVE_TICKS,
                0L, 0, player.getData(TochaEscuraRegistry.COMMAND_COOLDOWN_END), COOLDOWN_TICKS);
    }
}
