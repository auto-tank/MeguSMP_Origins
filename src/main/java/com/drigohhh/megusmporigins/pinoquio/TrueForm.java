package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.compat.CpmCompat;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PymScaling;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Forma Verdadeira e Aura de Sofrimento (3ª habilidade do Pinóquio Evoluído, /megusmp_origins_true_form): o poder do
// NeoOrigins só roda o comando; daqui para frente é o MeguSMP Origins. "Ele acredita nas próprias mentiras."
// - Só com a Barra de Dor (PainBar) em 100%, com o corpo funcionando e fora da recarga de 3min30 (que conta do fim da
//   forma e fica salva com o jogador; a barra continua enchendo nela).
// - Windup de 3s: ele trava no lugar tremendo (TrueFormClient), fumaça e almas se juntam nele e o batimento acelera.
//   Golpes não cancelam; se o corpo parar (petrificar), cancela sem gastar a Dor.
// - Ao fim: todos a 16 blocos (aliados também) ficam cegos por 2s (Cegueira e Escuridão), vem o grito (o rugido do
//   Warden e o grito do Ghast, bem graves) e ele aparece na forma nova: 2,5 blocos de altura pelo Pym (a voz engrossa
//   no Simple Voice Chat; alcance e degrau crescem junto, o resto é compensado; sem o Pym, a escala vanilla), o modelo
//   do CPM da forma (CpmCompat), 35 corações (enche a vida), imune a repulsão, a Lentidão e aos efeitos da tag
//   megusmp_origins:imobilizadores, e se solta das raízes do Iron's Spells.
// - A forma gasta a Barra de Dor: 100% em 1min30. A dor que ele presencia ou toma nela enche a barra e a estende. Zerou,
//   ela acaba e a recarga começa.
// - A aura (6 blocos) fere todos que estão dentro, aliados também, e ele mesmo, a cada segundo, com dano que ignora
//   armadura (tipo megusmp_origins:guilt, que não é mágico: a resistência mágica das origins não reduz): meio coração,
//   1 coração depois de 5s dentro dela e 1 coração e meio depois de 15s (contado para cada um; para ele, desde a
//   transformação). Quem está dentro fica com Lentidão III, e ele recupera 50% do dano que causa nos outros. A própria
//   aura pode deixá-lo sem vida: aí ele petrifica e a forma acaba.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TrueForm {
    // Tipo de dano próprio (data/megusmp_origins/damage_type): ignora armadura e não empurra
    public static final ResourceKey<DamageType> GUILT =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "guilt"));
    // Efeitos que não pegam na forma (Lentidão, os de feitiços que prendem...): editável sem mexer no código
    public static final TagKey<MobEffect> IMMOBILIZING =
            TagKey.create(Registries.MOB_EFFECT, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "imobilizadores"));
    private static final ResourceLocation IRONS_ROOT = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "root");

    private static final int WINDUP_TICKS = 3 * 20;
    private static final int FORM_TICKS = 90 * 20;
    private static final double DRAIN_PER_TICK = PainBar.MAX / FORM_TICKS;
    public static final int COOLDOWN_TICKS = 210 * 20;
    private static final double BLIND_RADIUS = 16.0;
    private static final int BLIND_TICKS = 2 * 20;
    private static final double AURA_RADIUS = 6.0;
    private static final int AURA_SLOWNESS_TICKS = 40;
    private static final int AURA_SLOWNESS_AMPLIFIER = 2;
    private static final float LIFESTEAL = 0.5f;
    // 2,5 blocos de altura (o jogador tem 1,8)
    private static final double SCALE = 2.5 / 1.8;
    private static final double MAX_HEALTH = 70.0;
    // O que o Pehkui mudaria com o tamanho e deve ficar normal (alcance e degrau crescem)
    private static final List<String> COMPENSATED = List.of("pehkui:motion", "pehkui:jump_height", "pehkui:attack",
            "pehkui:defense", "pehkui:knockback", "pehkui:health", "pehkui:falling", "pehkui:projectiles",
            "pehkui:explosions", "pehkui:mining_speed", "pehkui:attack_speed");
    // Marca de quem ficou grande (para desfazer no login, se o jogo fechou no meio da forma)
    private static final String SIZE_TAG = "megusmp_origins_true_form_size";

    private static final ResourceLocation STATE_ID = id("true_form_state");
    private static final ResourceLocation FROZEN_SPEED_ID = id("true_form_frozen_speed");
    private static final ResourceLocation FROZEN_JUMP_ID = id("true_form_frozen_jump");
    private static final ResourceLocation FROZEN_SWIM_ID = id("true_form_frozen_swim");
    private static final ResourceLocation HEALTH_ID = id("true_form_health");
    private static final ResourceLocation KNOCKBACK_ID = id("true_form_knockback");
    private static final ResourceLocation SCALE_ID = id("true_form_scale");

    private static final class Windup {
        final long endsAt;
        int ticks;
        int nextBeat;

        Windup(long endsAt) {
            this.endsAt = endsAt;
        }
    }

    private static final class Form {
        int ticks;
        int selfSeconds;
        // Há quantos segundos seguidos cada um está dentro da aura
        final Map<UUID, Integer> inside = new HashMap<>();
    }

    // Só no servidor
    private static final Map<UUID, Windup> WINDUPS = new HashMap<>();
    private static final Map<UUID, Form> FORMS = new HashMap<>();

    private TrueForm() {}

    // Vale nos dois lados: o estado vai pelo atributo sincronizado
    public static boolean isWindingUp(Player player) {
        double state = stateOf(player);
        return state > 0.5 && state < 1.5;
    }

    public static boolean isInForm(Player player) {
        return stateOf(player) >= 1.5;
    }

    private static double stateOf(Player player) {
        return player.getAttributes().hasAttribute(PinoquioRegistry.TRUE_FORM)
                ? player.getAttributeValue(PinoquioRegistry.TRUE_FORM) : 0.0;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_true_form")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    tryStart(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void tryStart(ServerPlayer player) {
        if (!PainBar.isEvolved(player) || !SkillClocks.freshPress(player, SkillClock.TRUE_FORM)
                || WINDUPS.containsKey(player.getUUID()) || FORMS.containsKey(player.getUUID())) {
            return;
        }
        if (ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            if (ClockworkBody.isHeartForm(player)) {
                player.displayClientMessage(Component.literal("O coração não consegue se transformar"), true);
            }
            return;
        }
        SkillClocks.clampStoredTime(player, PinoquioRegistry.TRUE_FORM_ENDED, 0L);
        if (SkillClocks.refuseIfCooling(player, player.getData(PinoquioRegistry.TRUE_FORM_ENDED), COOLDOWN_TICKS,
                "Forma Verdadeira")) {
            return;
        }
        double pain = PainBar.pain(player);
        if (pain < PainBar.MAX) {
            player.displayClientMessage(Component.literal("Dor insuficiente (" + (int) pain + "%)")
                    .withStyle(ChatFormatting.DARK_RED), true);
            return;
        }
        WINDUPS.put(player.getUUID(), new Windup(player.level().getGameTime() + WINDUP_TICKS));
        setState(player, 1);
        setModifier(player, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, NeoForgeMod.SWIM_SPEED, FROZEN_SWIM_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK,
                SoundSource.PLAYERS, 1.5f, 0.5f);
        player.displayClientMessage(Component.literal("A dor transborda...").withStyle(ChatFormatting.DARK_RED), true);
    }

    // ===== Tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        Windup windup = WINDUPS.get(id);
        if (windup != null) {
            tickWindup(player, windup);
        }
        Form form = FORMS.get(id);
        if (form != null) {
            tickForm(player, form);
        }
        syncClock(player);
    }

    private static void tickWindup(ServerPlayer player, Windup windup) {
        if (!player.isAlive() || ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            abortWindup(player);
            return;
        }
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        // Fumaça e almas vindo de todos os lados até ele
        for (int i = 0; i < 4; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            Vec3 from = new Vec3(center.x + Math.cos(angle) * 3.0, player.getY() + random.nextDouble() * 2.5,
                    center.z + Math.sin(angle) * 3.0);
            Vec3 toward = center.subtract(from).normalize();
            ParticleOptions particle = i % 2 == 0 ? ParticleTypes.SCULK_SOUL : ParticleTypes.LARGE_SMOKE;
            level.sendParticles(particle, from.x, from.y, from.z, 0, toward.x, toward.y, toward.z, 0.18);
        }
        // O batimento acelera e fica mais agudo
        if (windup.ticks >= windup.nextBeat) {
            float progress = windup.ticks / (float) WINDUP_TICKS;
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                    SoundSource.PLAYERS, 2.0f, 0.7f + 0.8f * progress);
            windup.nextBeat = windup.ticks + Math.max(4, 16 - windup.ticks / 5);
        }
        windup.ticks++;
        if (level.getGameTime() >= windup.endsAt) {
            transform(player);
        }
    }

    private static void tickForm(ServerPlayer player, Form form) {
        if (!player.isAlive() || ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            end(player, false);
            return;
        }
        PainBar.add(player, -DRAIN_PER_TICK);
        if (PainBar.pain(player) <= 0.0) {
            end(player, true);
            return;
        }
        // Imparável: as raízes do Iron's Spells (ele fica montado nelas) se desfazem
        Entity vehicle = player.getVehicle();
        if (vehicle != null && IRONS_ROOT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()))) {
            vehicle.discard();
        }
        ServerLevel level = player.serverLevel();
        if (form.ticks % 4 == 0) {
            level.sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + player.getBbHeight() * 0.6,
                    player.getZ(), 2, 0.5, 0.8, 0.5, 0.02);
            level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + player.getBbHeight() * 0.4,
                    player.getZ(), 3, 0.6, 0.8, 0.6, 0.01);
        }
        if (form.ticks % 20 == 0) {
            pulse(player, form);
        }
        form.ticks++;
    }

    // ===== Transformar =====

    private static void transform(ServerPlayer player) {
        WINDUPS.remove(player.getUUID());
        removeFreeze(player);
        ServerLevel level = player.serverLevel();

        // Todos por perto ficam cegos por 2s (aliados também)
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BLIND_RADIUS),
                e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
                        && e.distanceToSqr(player) <= BLIND_RADIUS * BLIND_RADIUS)) {
            entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0), player);
            entity.addEffect(new MobEffectInstance(MobEffects.DARKNESS, BLIND_TICKS, 0), player);
        }
        // O grito
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.PLAYERS,
                4.0f, 0.6f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GHAST_SCREAM, SoundSource.PLAYERS,
                4.0f, 0.5f);
        double y = player.getY() + player.getBbHeight() * 0.5;
        level.sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), y, player.getZ(), 80, 0.8, 1.2, 0.8, 0.08);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), y, player.getZ(), 60, 0.8, 1.2, 0.8, 0.05);
        level.sendParticles(ParticleTypes.SOUL, player.getX(), y, player.getZ(), 40, 1.0, 1.2, 1.0, 0.05);

        FORMS.put(player.getUUID(), new Form());
        setState(player, 2);
        grow(player);
        double maxHealth = valueWithout(player, Attributes.MAX_HEALTH, HEALTH_ID);
        if (maxHealth > 0) {
            setModifier(player, Attributes.MAX_HEALTH, HEALTH_ID, MAX_HEALTH / maxHealth - 1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        player.setHealth(player.getMaxHealth());
        setModifier(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
        clearImmobilizing(player);
        CpmCompat.setTrueFormModel(player);
        player.displayClientMessage(Component.literal("Ele acredita nas próprias mentiras")
                .withStyle(ChatFormatting.DARK_RED), true);
    }

    // 2,5 blocos: pelo Pym (com o Pehkui compensando o que não cresce) ou pela escala vanilla
    private static void grow(ServerPlayer player) {
        if (PymScaling.pymLoaded()) {
            PymScaling.apply(player, SCALE, PymScaling.pehkuiLoaded() ? COMPENSATED : List.of());
        } else {
            setModifier(player, Attributes.SCALE, SCALE_ID, SCALE - 1.0, AttributeModifier.Operation.ADD_VALUE);
        }
        player.getPersistentData().putBoolean(SIZE_TAG, true);
    }

    private static void shrink(ServerPlayer player) {
        if (PymScaling.pymLoaded()) {
            PymScaling.reset(player, PymScaling.pehkuiLoaded() ? COMPENSATED : List.of());
        }
        removeModifier(player, Attributes.SCALE, SCALE_ID);
        player.getPersistentData().remove(SIZE_TAG);
    }

    // ===== A aura =====

    private static void pulse(ServerPlayer player, Form form) {
        ServerLevel level = player.serverLevel();
        Set<UUID> seen = new HashSet<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AURA_RADIUS),
                e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
                        && !(e instanceof Player target && target.isCreative())
                        && e.distanceToSqr(player) <= AURA_RADIUS * AURA_RADIUS)) {
            seen.add(entity.getUUID());
            int seconds = form.inside.merge(entity.getUUID(), 1, Integer::sum);
            entity.hurt(level.damageSources().source(GUILT, player), auraDamage(seconds));
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, AURA_SLOWNESS_TICKS,
                    AURA_SLOWNESS_AMPLIFIER), player);
        }
        form.inside.keySet().retainAll(seen);
        // Ele também sofre com a própria culpa
        form.selfSeconds++;
        player.hurt(level.damageSources().source(GUILT), auraDamage(form.selfSeconds));
        // A borda da aura
        for (int i = 0; i < 24; i++) {
            double angle = i * Mth.TWO_PI / 24;
            level.sendParticles(ParticleTypes.SMOKE, player.getX() + Math.cos(angle) * AURA_RADIUS, player.getY() + 0.2,
                    player.getZ() + Math.sin(angle) * AURA_RADIUS, 1, 0.0, 0.05, 0.0, 0.0);
        }
    }

    // Meio coração, 1 coração depois de 5s e 1 coração e meio depois de 15s
    private static float auraDamage(int seconds) {
        return seconds > 15 ? 3.0f : seconds > 5 ? 2.0f : 1.0f;
    }

    // Ele recupera metade do dano que a aura causa nos outros
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (source.is(GUILT) && source.getEntity() instanceof ServerPlayer owner && owner != event.getEntity()
                && FORMS.containsKey(owner.getUUID())) {
            float dealt = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
            if (dealt > 0.0f) {
                owner.heal(dealt * LIFESTEAL);
            }
        }
    }

    // ===== Imparável =====

    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof Player player && isInForm(player) && isImmobilizing(event.getEffectInstance().getEffect())) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private static boolean isImmobilizing(Holder<MobEffect> effect) {
        return effect.value() == MobEffects.MOVEMENT_SLOWDOWN.value() || effect.is(IMMOBILIZING);
    }

    private static void clearImmobilizing(ServerPlayer player) {
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (isImmobilizing(effect.getEffect())) {
                player.removeEffect(effect.getEffect());
            }
        }
    }

    // ===== Acabar =====

    // A forma acaba (a Dor zerou, o corpo parou, saiu do jogo...): volta ao tamanho e ao modelo normais e a recarga
    // começa. message = o aviso de que a culpa passou
    private static void end(ServerPlayer player, boolean message) {
        if (FORMS.remove(player.getUUID()) == null) {
            return;
        }
        setState(player, 0);
        shrink(player);
        removeModifier(player, Attributes.MAX_HEALTH, HEALTH_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_ID);
        if (!ClockworkBody.isHeartForm(player)) {
            CpmCompat.resetModel(player);
        }
        player.setData(PinoquioRegistry.TRUE_FORM_ENDED, player.level().getGameTime());
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.6, 0.8, 0.6, 0.03);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, 2.0f, 0.6f);
        if (message) {
            player.displayClientMessage(Component.literal("A culpa se dissipa").withStyle(ChatFormatting.GRAY), true);
        }
    }

    // O windup parou antes de transformar: nada é gasto
    private static void abortWindup(ServerPlayer player) {
        if (WINDUPS.remove(player.getUUID()) == null) {
            return;
        }
        removeFreeze(player);
        setState(player, 0);
    }

    // O corpo parou (Posso me mexer! Posso falar!): o windup cancela e a forma acaba
    public static void stop(ServerPlayer player) {
        abortWindup(player);
        end(player, false);
    }

    private static void removeFreeze(ServerPlayer player) {
        removeModifier(player, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID);
        removeModifier(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID);
        removeModifier(player, NeoForgeMod.SWIM_SPEED, FROZEN_SWIM_ID);
    }

    // ===== O relógio =====

    // O windup e a forma (o fim estimado pela Dor que resta) e depois a recarga
    private static void syncClock(ServerPlayer player) {
        long now = player.level().getGameTime();
        Windup windup = WINDUPS.get(player.getUUID());
        long activeEnd = 0L;
        int activeTicks = 0;
        if (windup != null) {
            activeEnd = windup.endsAt;
            activeTicks = WINDUP_TICKS;
        } else if (FORMS.containsKey(player.getUUID())) {
            activeEnd = now + (long) Math.ceil(PainBar.pain(player) / DRAIN_PER_TICK);
            activeTicks = FORM_TICKS;
        }
        long ended = player.getData(PinoquioRegistry.TRUE_FORM_ENDED);
        long cooldownEnd = ended == 0L ? 0L : ended + COOLDOWN_TICKS;
        SkillClocks.sync(player, SkillClock.TRUE_FORM, PainBar.isEvolved(player), activeEnd, activeTicks, 0L, 0,
                cooldownEnd, COOLDOWN_TICKS);
    }

    // ===== Morte, entrada e saída =====

    // Uma morte de verdade (vazio, /kill): a forma acaba sem aviso. As comuns já viraram estátua (ClockworkBody), o que
    // chama stop
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stop(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stop(player);
        }
    }

    // O jogo fechou no meio da forma: o tamanho volta ao normal (o resto é temporário e já sumiu)
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().getBoolean(SIZE_TAG)) {
            shrink(player);
        }
    }

    // ===== Modificadores (mesmo padrão do ClockworkBody) =====

    private static void setState(ServerPlayer player, int state) {
        if (state == 0) {
            removeModifier(player, PinoquioRegistry.TRUE_FORM, STATE_ID);
        } else {
            setModifier(player, PinoquioRegistry.TRUE_FORM, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
        }
    }

    private static double valueWithout(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        removeModifier(player, attribute, id);
        AttributeInstance instance = player.getAttribute(attribute);
        return instance == null ? 0 : instance.getValue();
    }

    private static void setModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
