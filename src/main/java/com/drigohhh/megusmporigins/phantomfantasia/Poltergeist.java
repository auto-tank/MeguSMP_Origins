package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.Overload;
import com.drigohhh.megusmporigins.fragmentado.SpectralForm;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.monarca.Spectres;
import com.drigohhh.megusmporigins.network.DisguisePayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.phantomfantasia.PoltergeistDisguise.Disguise;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

// Poltergeist (skill 1 do Phantom Fantasia) e Errante (skill 1 do Fragmentado): duas skills de origens diferentes,
// com o mesmo funcionamento, aqui. Cada uma tem o próprio poder e o próprio comando (/megusmp_origins_poltergeist e
// /megusmp_origins_fragmentado_errante), o próprio nome nas mensagens e a própria recarga. Só na forma espectral: mirando (até 5 blocos) num mob ou num jogador com no máximo 40 de vida
// máxima. A tecla decide pelo tempo segurada (o pacote dela chega antes da ativação, ver SkillKeyPayload):
// - um toque (solta antes de HOLD_TICKS) toma o corpo na versão física: ele continua com a própria aparência, o próprio
//   tamanho e a própria velocidade, só com a vida do mob;
// - segurada até HOLD_TICKS, ele vira o mob (a versão de baixo).
// Fora isso as duas são iguais: a canalização, a recarga, a saída (a mesma tecla, depois de 10s) e o que acontece se o
// corpo morrer.
// - Num mob: 0,5s de canalização (as almas vão até ele) e ele entra no corpo. O mob some e
//   ele fica no lugar, desenhado como o mob (PoltergeistDisguise), com o tamanho, os olhos, a vida e a velocidade dele
//   (no ritmo de um jogador, e nunca mais devagar que um), alcance, degrau e queda segura na mesma proporção do tamanho
//   (a queda segura nunca menor que a de um jogador), e nenhum comportamento do mob; o dano e a repulsão das mãos
//   continuam os de jogador. Fora da forma fantasmagórica, ele ataca, constrói e usa itens com o próprio inventário.
//   Mobs aquáticos, as bestas do Monarca (Spectres) e os da tag megusmp_origins:poltergeist_blacklist (do datapack à
//   parte) não servem de corpo; num mob que
//   voa, ele voa como na forma fantasmagórica, sem dano de queda.
//   Pode ficar no corpo para sempre; depois de 10s nele, a mesma tecla sai: o mob volta vivo ali, com a vida que o
//   corpo tinha. Se o corpo morrer, o mob morre de verdade (os drops dele caem, e a morte é forçada se outro mod a
//   negar) e ele volta à forma fantasmagórica. Qualquer saída deixa 1 minuto de recarga. Sair do jogo (ou o servidor
//   desligar ou cair) não tira ele do corpo: o corpo fica guardado nos dados do jogador e, ao entrar de novo, ele
//   continua no mesmo mob (saveBody); só com o Além do Limite ativo o corpo vira pó, como em qualquer saída.
// - Num jogador: a disputa espiritual e os 10s no corpo dele (SpiritDuel), com toque ou segurando. A Errante do
//   Fragmentado Evoluído (marca megusmp_origins:fragmentado_evolved) só toma corpos de mobs: os jogadores nem entram na mira.
// Ele só morre de verdade quando o espírito zera (GhostlyComposition); aí o corpo morre junto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Poltergeist {
    static final double RANGE = 5.0;
    static final float MAX_TARGET_HEALTH = 40.0f;
    private static final int CHANNEL_TICKS = 10;
    private static final double CHANNEL_KEEP_RANGE = RANGE + 2.0;
    private static final int MIN_STAY_TICKS = 10 * 20;
    // Segurar a tecla por esse tempo vira o mob; soltar antes toma o corpo na versão física
    private static final int HOLD_TICKS = 10;
    static final int MOB_COOLDOWN_TICKS = 60 * 20;
    static final int PLAYER_COOLDOWN_TICKS = 2 * 60 * 20;
    // O mob anda com a velocidade ao quadrado (o vanilla multiplica a velocidade pelo próprio impulso); nunca mais
    // devagar que um jogador (um zumbi andaria a metade), e até um limite, para um bicho rápido não voar
    private static final double MAX_SPEED = 0.15;
    private static final float PLAYER_HEIGHT = 1.8f;

    private static final ResourceLocation BODY_ID = id("phantom_body_state");
    static final ResourceLocation HEALTH_ID = id("poltergeist_health");
    private static final ResourceLocation SPEED_ID = id("poltergeist_speed");
    private static final ResourceLocation STEP_ID = id("poltergeist_step");
    private static final ResourceLocation ENTITY_REACH_ID = id("poltergeist_entity_reach");
    private static final ResourceLocation BLOCK_REACH_ID = id("poltergeist_block_reach");
    private static final ResourceLocation SAFE_FALL_ID = id("poltergeist_safe_fall");
    private static final TagKey<EntityType<?>> FLYERS = TagKey.create(Registries.ENTITY_TYPE, id("poltergeist_flyers"));
    // Mobs que nunca servem de corpo. A tag não vem no mod: fica num datapack à parte, carregado no modpack (o
    // megusmp_origins_poltergeist_blacklist, em .vscode/datapacks); sem ele, a lista é vazia
    private static final TagKey<EntityType<?>> BLACKLIST = TagKey.create(Registries.ENTITY_TYPE, id("poltergeist_blacklist"));

    // physical: a versão física (um toque), com a própria aparência
    private record MobBody(CompoundTag data, long enteredAt, boolean physical) {}

    // O corpo de mob guardado nos dados do jogador (ver saveBody)
    private static final String SAVED_BODY_KEY = "megusmp_origins_saved_mob_body";
    // Quanto tempo depois de entrar ele tem para voltar a ser Fragmentado/Phantom antes de o mob guardado voltar ao mundo
    private static final int RESTORE_GRACE_TICKS = 5 * 20;

    private static final class Channel {
        final Mob target;
        // A versão física (um toque): com a própria aparência
        final boolean physical;
        int ticks;

        Channel(Mob target, boolean physical) {
            this.target = target;
            this.physical = physical;
        }
    }

    // Só no servidor
    private static final Map<UUID, MobBody> MOB_BODIES = new HashMap<>();
    private static final Map<UUID, Channel> CHANNELING = new HashMap<>();
    // Quem apertou a tecla e ainda a segura → o gameTime do aperto (toque ou segurar ainda não decidido)
    private static final Map<UUID, Long> PENDING = new HashMap<>();
    // A skill que cada jogador usou (POLTERGEIST ou ERRANTE): dá o nome nas mensagens e separa as recargas
    private static final Map<UUID, String> SKILL = new HashMap<>();
    // Fim da recarga por jogador e skill (cooldownKey): trocar de origem não leva a recarga de uma para a outra
    private static final Map<String, Long> COOLDOWN_ENDS = new HashMap<>();
    // A duração da última recarga de cada um (para o anel do relógio começar cheio)
    private static final Map<String, Integer> COOLDOWN_PHASE = new HashMap<>();
    // Contagem de apertos de tecla de habilidade no último uso (ver WindUp): segurar a tecla não repete a habilidade
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private Poltergeist() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static int body(Player player) {
        return (int) player.getAttributeValue(PhantomFantasiaRegistry.BODY);
    }

    public static final String POLTERGEIST = "Poltergeist";
    public static final String ERRANTE = "Errante";

    // Chamados pelos poderes do NeoOrigins (que rodam comandos com permissão 2): o Poltergeist do Phantom Fantasia e o
    // Errante do Fragmentado
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_poltergeist")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException(), POLTERGEIST);
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("megusmp_origins_fragmentado_errante")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException(), ERRANTE);
                    return 1;
                }));
    }

    static String skillName(ServerPlayer player) {
        return SKILL.getOrDefault(player.getUUID(), POLTERGEIST);
    }

    private static String cooldownKey(ServerPlayer player) {
        return player.getUUID() + "/" + skillName(player);
    }

    // Fragmentado ou Phantom Fantasia (os dois têm a marca do Fragmentado), fora de qualquer corpo
    private static boolean isFreeSpirit(ServerPlayer player) {
        return SpectralForm.isFantasma(player) && SpectralForm.isSpectral(player);
    }

    // Na forma espectral, a tecla decide pelo tempo segurada: um toque é a versão física, segurada até HOLD_TICKS vira
    // o mob. Num corpo de mob (qualquer versão), qualquer aperto sai dele.
    private static void use(ServerPlayer player, String skill) {
        if (!SpectralForm.isFantasma(player)) {
            return;
        }
        SKILL.put(player.getUUID(), skill);
        if (!freshPress(player) || CHANNELING.containsKey(player.getUUID())
                || PENDING.containsKey(player.getUUID()) || SpiritDuel.isInvolved(player) || MindlessDungeon.isCasting(player)) {
            return;
        }
        int body = body(player);
        if (body == PhantomFantasiaRegistry.BODY_MOB) {
            tryLeaveMob(player);
            return;
        }
        if (body != PhantomFantasiaRegistry.BODY_GHOST || !isFreeSpirit(player)) {
            return;
        }
        // O pacote da tecla chega antes da ativação: um toque rápido já chega aqui como solta
        if (!SkillKeyPayload.isHeld(player)) {
            startPossession(player, true);
            return;
        }
        PENDING.put(player.getUUID(), player.level().getGameTime());
    }

    // physical: um toque (a versão física); senão, a tecla foi segurada (vira o mob)
    private static void startPossession(ServerPlayer player, boolean physical) {
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal(skillName(player) + " em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        LivingEntity target = raycast(player, onlyMobs(player));
        if (target == null) {
            player.displayClientMessage(Component.literal("Nenhum corpo ao seu alcance"), true);
            return;
        }
        if (MediadorAllies.isAlly(player, target)) {
            player.displayClientMessage(Component.literal("Esse corpo é de um aliado"), true);
            return;
        }
        if (target.getMaxHealth() > MAX_TARGET_HEALTH) {
            player.displayClientMessage(Component.literal("Esse corpo é forte demais para você (mais de 40 de vida)"), true);
            return;
        }
        if (target instanceof Mob mob && isAquatic(mob)) {
            player.displayClientMessage(Component.literal("Esse corpo só vive na água"), true);
            return;
        }
        if (target instanceof Mob mob && mob.getType().is(BLACKLIST)) {
            player.displayClientMessage(Component.literal("Esse corpo não aceita um espírito"), true);
            return;
        }
        // As bestas invocadas pelo Monarca já têm dono
        if (target instanceof Mob mob && Spectres.isSpectre(mob)) {
            player.displayClientMessage(Component.literal("Esse corpo já pertence a outro senhor"), true);
            return;
        }
        if (target instanceof ServerPlayer victim) {
            String refusal = SpiritDuel.refusal(victim);
            if (refusal != null) {
                player.displayClientMessage(Component.literal(refusal), true);
                return;
            }
            SpiritDuel.start(player, victim);
        } else if (target instanceof Mob mob) {
            CHANNELING.put(player.getUUID(), new Channel(mob, physical));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.VEX_CHARGE, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    // O Fragmentado Evoluído não possui mais jogadores (a Errante dele só mira mobs); o Poltergeist continua igual
    private static boolean onlyMobs(ServerPlayer player) {
        return ERRANTE.equals(skillName(player))
                && player.getAttributeValue(FragmentadoRegistry.FRAGMENTADO_EVOLVED) > 0;
    }

    @Nullable
    private static LivingEntity raycast(ServerPlayer player, boolean onlyMobs) {
        return raycast(player, RANGE, entity -> entity instanceof Mob || (!onlyMobs && entity instanceof Player));
    }

    // A primeira entidade na mira, até range blocos, sem atravessar blocos (também a do Mindless Dungeon)
    @Nullable
    static LivingEntity raycast(ServerPlayer player, double range, Predicate<Entity> accepts) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        AABB area = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, area,
                entity -> entity != player && accepts.test(entity) && entity.isAlive() && entity.isPickable(),
                eye.distanceToSqr(end));
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    static boolean isChanneling(ServerPlayer player) {
        return CHANNELING.containsKey(player.getUUID());
    }

    static void setCooldown(ServerPlayer player, int ticks) {
        COOLDOWN_ENDS.put(cooldownKey(player), player.level().getGameTime() + ticks);
        COOLDOWN_PHASE.put(cooldownKey(player), ticks);
    }

    // O relógio acima da fome: só a recarga, em cinza (1min saindo de um mob, 2min depois de um jogador). Cada origem tem
    // o seu: o Poltergeist (o Phantom Fantasia, que tem a marca do Third Eye Tango) e o Errante (o Fragmentado). Dentro
    // dos corpos, nada (o Além do Limite tem o relógio próprio, OverloadClockHud).
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean fantasma = SpectralForm.isFantasma(player);
        boolean phantom = fantasma && player.getAttributeValue(PhantomFantasiaRegistry.THIRD_EYE) > 0;
        String skill = phantom ? POLTERGEIST : ERRANTE;
        String key = player.getUUID() + "/" + skill;
        Long end = COOLDOWN_ENDS.get(key);
        long cooldownEnd = end == null ? 0L : end;
        int phase = COOLDOWN_PHASE.getOrDefault(key, MOB_COOLDOWN_TICKS);
        SkillClocks.sync(player, SkillClock.POLTERGEIST, phantom, 0L, 0, 0L, 0, cooldownEnd, phase);
        SkillClocks.sync(player, SkillClock.ERRANTE, fantasma && !phantom, 0L, 0, 0L, 0, cooldownEnd, phase);
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(cooldownKey(player));
        return end == null ? 0 : end - player.level().getGameTime();
    }

    // ===== Canalização (como a da Possessão do Fragmentado) =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // Toque ou segurar: soltou antes do tempo é a versão física; segurou até o fim, vira o mob
        for (UUID uuid : List.copyOf(PENDING.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            long start = PENDING.get(uuid);
            if (player == null || player.isDeadOrDying() || !isFreeSpirit(player)
                    || SpiritDuel.isInvolved(player) || MindlessDungeon.isCasting(player)) {
                PENDING.remove(uuid);
            } else if (!SkillKeyPayload.isHeld(player)) {
                PENDING.remove(uuid);
                startPossession(player, true);
            } else if (player.level().getGameTime() - start >= HOLD_TICKS) {
                PENDING.remove(uuid);
                startPossession(player, false);
            }
        }

        for (UUID uuid : List.copyOf(CHANNELING.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            Channel channel = CHANNELING.get(uuid);
            if (player == null || !canKeepChanneling(player, channel.target)) {
                CHANNELING.remove(uuid);
                continue;
            }
            channel.ticks++;
            channelParticles(player, channel);
            if (channel.ticks >= CHANNEL_TICKS) {
                CHANNELING.remove(uuid);
                possessMob(player, channel.target, channel.physical);
            }
        }
    }

    private static boolean canKeepChanneling(ServerPlayer player, Mob target) {
        return !player.isDeadOrDying() && isFreeSpirit(player) && target.isAlive()
                && target.level() == player.level() && target.distanceToSqr(player) <= CHANNEL_KEEP_RANGE * CHANNEL_KEEP_RANGE;
    }

    private static void channelParticles(ServerPlayer player, Channel channel) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        Vec3 from = player.position().add(0, player.getBbHeight() * 0.6, 0);
        Vec3 to = channel.target.position().add(0, channel.target.getBbHeight() * 0.5, 0);
        float reach = Math.min(1, channel.ticks / (float) CHANNEL_TICKS);
        for (int i = 0; i < 3; i++) {
            Vec3 point = from.lerp(to, random.nextFloat() * reach);
            level.sendParticles(ParticleTypes.SOUL, point.x, point.y, point.z, 1, 0.05, 0.05, 0.05, 0.01);
        }
    }

    // ===== O corpo de um mob =====

    // Bichos da água não servem de corpo: pela classe, pelo jeito de andar (só na água) ou pela categoria de spawn, o
    // que pega também os de mods. Os anfíbios (axolote, tartaruga, sapo) andam em terra e servem.
    private static boolean isAquatic(Mob mob) {
        MobCategory category = mob.getType().getCategory();
        return mob instanceof WaterAnimal || mob.getNavigation() instanceof WaterBoundPathNavigation
                || category == MobCategory.WATER_CREATURE || category == MobCategory.WATER_AMBIENT
                || category == MobCategory.UNDERGROUND_WATER_CREATURE;
    }

    // Os voadores: pela classe ou pelo jeito de andar (pelo ar), e pela tag megusmp_origins:poltergeist_flyers os de mods que
    // alternam entre andar e voar, que não dá para reconhecer assim (como os pássaros do Alex's Mobs)
    private static boolean isFlyer(Mob mob) {
        return mob instanceof FlyingAnimal || mob instanceof FlyingMob || mob instanceof Bat || mob instanceof Vex
                || mob.getNavigation() instanceof FlyingPathNavigation || mob.getType().is(FLYERS);
    }

    // Num corpo de mob que voa, ele voa com as regras da forma fantasmagórica (GhostlyComposition, GhostFlightClient)
    // e sem dano de queda. Vale nos dois lados: o disfarce também vai para o cliente
    public static boolean inFlyingBody(Player player) {
        Disguise disguise = PoltergeistDisguise.of(player);
        return body(player) == PhantomFantasiaRegistry.BODY_MOB && disguise != null && disguise.flies();
    }

    // Como os voadores do vanilla
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof Player player && inFlyingBody(player)) {
            event.setCanceled(true);
        }
    }

    // physical: a versão física (um toque), com a própria aparência, tamanho e velocidade, só com a vida do mob
    private static void possessMob(ServerPlayer player, Mob mob, boolean physical) {
        ServerLevel level = player.serverLevel();
        CompoundTag data = new CompoundTag();
        mob.saveWithoutId(data);
        // Ao voltar, ele ganha um UUID novo e vem sem passageiros (que ficam no mundo quando o corpo some)
        data.remove("UUID");
        data.remove("Passengers");
        data.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString());
        Vec3 pos = mob.position();
        float yaw = mob.getYHeadRot();
        float pitch = mob.getXRot();

        mob.discard();
        player.resetFallDistance();
        player.teleportTo(level, pos.x, pos.y, pos.z, yaw, pitch);
        String name = enterBody(player, mob, data, physical, mob.getHealth());
        boolean flies = inFlyingBody(player);
        player.displayClientMessage(Component.literal("Você possuiu " + name + "!" + (flies ? " Esse corpo voa" : ""))
                .withStyle(ChatFormatting.DARK_AQUA), true);
    }

    // Entra no corpo: o estado, a vida, os atributos e o disfarce, tirados de mob (o do mundo, ou o recriado do que
    // ficou guardado no jogador, ver restoreSavedBody). Devolve o nome do mob, para as mensagens.
    private static String enterBody(ServerPlayer player, Mob mob, CompoundTag data, boolean physical, float health) {
        ServerLevel level = player.serverLevel();
        EntityDimensions size = mob.getDimensions(Pose.STANDING);
        double maxHealth = mob.getMaxHealth();
        double speed = mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
        String name = mob.getName().getString();
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        boolean flies = !physical && isFlyer(mob);
        Vec3 pos = player.position();

        MOB_BODIES.put(player.getUUID(), new MobBody(data, level.getGameTime(), physical));
        saveBody(player, health);
        setBody(player, PhantomFantasiaRegistry.BODY_MOB);
        if (physical) {
            setModifier(player, Attributes.MAX_HEALTH, HEALTH_ID, maxHealth - baseValue(player, Attributes.MAX_HEALTH),
                    AttributeModifier.Operation.ADD_VALUE);
        } else {
            applyMobStats(player, maxHealth, speed, size.height());
        }
        player.setHealth(Math.min(health, player.getMaxHealth()));

        if (!physical) {
            Disguise disguise = new Disguise(PoltergeistDisguise.MOB, type, data, null, name, size, flies);
            PoltergeistDisguise.setServer(player, disguise);
            player.refreshDimensions();
            DisguisePayload.broadcast(player, disguise);
        }

        level.sendParticles(ParticleTypes.SCULK_SOUL, pos.x, pos.y + size.height() * 0.5, pos.z, 25, 0.3, 0.6, 0.3, 0.05);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2f, 0.6f);
        return name;
    }

    // ===== O corpo guardado no jogador (sair do jogo e voltar) =====

    // O corpo fica guardado nos dados do próprio jogador (salvos com ele), desde a possessão: saindo do jogo, com o
    // servidor desligando ou caindo, o mob não volta ao mundo; ao entrar de novo, ele já está no mesmo corpo, com a
    // vida que o corpo tinha. A vida é regravada na saída (a do jogador volta do arquivo cortada na vida máxima normal).
    private static void saveBody(ServerPlayer player, float health) {
        MobBody body = MOB_BODIES.get(player.getUUID());
        if (body == null) {
            return;
        }
        CompoundTag saved = new CompoundTag();
        saved.put("data", body.data());
        saved.putBoolean("physical", body.physical());
        saved.putFloat("health", health);
        saved.putString("skill", skillName(player));
        player.getPersistentData().put(SAVED_BODY_KEY, saved);
    }

    private static void forgetSavedBody(ServerPlayer player) {
        player.getPersistentData().remove(SAVED_BODY_KEY);
    }

    // Saindo do jogo (ou com o servidor desligando) num corpo de mob: o corpo fica guardado e nada volta ao mundo. Só o
    // estado em memória e o disfarce (que os outros clientes guardam pelo id de rede) são limpos. Num corpo levado além
    // do limite (Além do Limite, do Fragmentado), a regra de sempre: qualquer saída o reduz a pó.
    private static void stowBody(ServerPlayer player) {
        if (!MOB_BODIES.containsKey(player.getUUID())) {
            return;
        }
        if (Overload.isActive(player)) {
            leaveMob(player, null, false);
            return;
        }
        saveBody(player, player.getHealth());
        MOB_BODIES.remove(player.getUUID());
        PoltergeistDisguise.setServer(player, null);
        DisguisePayload.broadcast(player, null);
    }

    // Ao entrar de novo, assim que as origens dele estiverem carregadas (os atributos do Fragmentado/Phantom vêm dos
    // poderes do NeoOrigins): volta ao corpo guardado. Se em RESTORE_GRACE_TICKS ele não for mais Fragmentado nem Phantom
    // (trocou de origem), o mob volta vivo ao mundo, ao lado dele.
    @SubscribeEvent
    public static void onSavedBodyTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 5 != 0
                || !player.getPersistentData().contains(SAVED_BODY_KEY) || MOB_BODIES.containsKey(player.getUUID())
                || !player.isAlive()) {
            return;
        }
        CompoundTag saved = player.getPersistentData().getCompound(SAVED_BODY_KEY);
        if (isFreeSpirit(player) && !SpiritDuel.isInvolved(player)) {
            restoreSavedBody(player, saved);
        } else if (player.tickCount >= RESTORE_GRACE_TICKS && !SpectralForm.isFantasma(player)) {
            forgetSavedBody(player);
            Entity restored = EntityType.loadEntityRecursive(saved.getCompound("data").copy(), player.serverLevel(), entity -> {
                entity.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
                return entity;
            });
            if (restored != null) {
                if (restored instanceof LivingEntity living) {
                    living.setHealth(Math.max(1.0f, saved.getFloat("health")));
                }
                player.serverLevel().addFreshEntity(restored);
            }
        }
    }

    private static void restoreSavedBody(ServerPlayer player, CompoundTag saved) {
        CompoundTag data = saved.getCompound("data");
        // Recriado só para ler o tamanho, a vida e a velocidade: não entra no mundo
        Entity loaded = EntityType.loadEntityRecursive(data.copy(), player.serverLevel(), entity -> entity);
        if (!(loaded instanceof Mob mob)) {
            // O mob não existe mais (o mod dele saiu do modpack): não tem para onde voltar
            forgetSavedBody(player);
            player.displayClientMessage(Component.literal("Seu corpo não pôde ser recuperado").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (saved.contains("skill")) {
            SKILL.put(player.getUUID(), saved.getString("skill"));
        }
        String name = enterBody(player, mob, data, saved.getBoolean("physical"), Math.max(1.0f, saved.getFloat("health")));
        player.displayClientMessage(Component.literal("Você voltou ao corpo de " + name).withStyle(ChatFormatting.DARK_AQUA), true);
    }

    // Vida e velocidade do mob, e o resto na proporção do tamanho (como a forma de coração do Pinóquio). O dano e a
    // repulsão das mãos continuam os de um jogador: um urso polar não bate como urso polar. A queda segura só cresce:
    // num bicho pequeno ela ficava menor que a altura do pulo, e pular no chão plano já tirava vida.
    private static void applyMobStats(ServerPlayer player, double maxHealth, double speed, float height) {
        setModifier(player, Attributes.MAX_HEALTH, HEALTH_ID, maxHealth - baseValue(player, Attributes.MAX_HEALTH),
                AttributeModifier.Operation.ADD_VALUE);
        double baseSpeed = baseValue(player, Attributes.MOVEMENT_SPEED);
        double walk = Mth.clamp(speed * speed, baseSpeed, MAX_SPEED);
        setModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, walk - baseSpeed, AttributeModifier.Operation.ADD_VALUE);
        double scale = height / PLAYER_HEIGHT - 1.0;
        setModifier(player, Attributes.STEP_HEIGHT, STEP_ID, scale, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, Attributes.ENTITY_INTERACTION_RANGE, ENTITY_REACH_ID, scale, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH_ID, scale, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID, Math.max(scale, 0.0),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static void removeMobStats(ServerPlayer player) {
        removeModifier(player, Attributes.MAX_HEALTH, HEALTH_ID);
        removeModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
        removeModifier(player, Attributes.STEP_HEIGHT, STEP_ID);
        removeModifier(player, Attributes.ENTITY_INTERACTION_RANGE, ENTITY_REACH_ID);
        removeModifier(player, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH_ID);
        removeModifier(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID);
    }

    // Sai do corpo de mob agora, sem os 10s mínimos (o corpo que virou pó, do Além do Limite)
    public static void leaveBody(ServerPlayer player) {
        leaveMob(player, null, false);
    }

    private static void tryLeaveMob(ServerPlayer player) {
        MobBody body = MOB_BODIES.get(player.getUUID());
        if (body == null) {
            return;
        }
        long stayed = player.level().getGameTime() - body.enteredAt();
        if (stayed < MIN_STAY_TICKS) {
            player.displayClientMessage(Component.literal("Você só consegue sair desse corpo daqui a "
                    + (MIN_STAY_TICKS - stayed + 19) / 20 + "s"), true);
            return;
        }
        leaveMob(player, null, false);
    }

    // Sai do corpo do mob: ele volta ali, vivo (com a vida do corpo) ou morto (death: o que matou o corpo). dying: o
    // jogador está morrendo de verdade, então a vida dele não é mexida
    private static void leaveMob(ServerPlayer player, @Nullable DamageSource death, boolean dying) {
        MobBody body = MOB_BODIES.remove(player.getUUID());
        if (body == null) {
            return;
        }
        forgetSavedBody(player);
        // Um corpo levado além do limite (Além do Limite, do Fragmentado) não volta vivo: qualquer saída o reduz a pó
        if (death == null && Overload.isActive(player)) {
            death = Overload.crumbleSource(player);
        }
        Overload.end(player);
        ServerLevel level = player.serverLevel();
        float bodyHealth = player.getHealth();
        Entity restored = EntityType.loadEntityRecursive(body.data(), level, entity -> {
            entity.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            return entity;
        });
        if (restored != null) {
            if (restored instanceof LivingEntity living) {
                living.setHealth(death != null ? 1.0f : Math.max(1.0f, bodyHealth));
            }
            level.addFreshEntity(restored);
            if (death != null && restored instanceof LivingEntity living) {
                killBody(living, death);
            }
        }

        removeMobStats(player);
        setBody(player, PhantomFantasiaRegistry.BODY_GHOST);
        PoltergeistDisguise.setServer(player, null);
        player.refreshDimensions();
        DisguisePayload.broadcast(player, null);
        if (!dying) {
            player.setHealth(player.getMaxHealth());
        }
        setCooldown(player, MOB_COOLDOWN_TICKS);
        SpectralForm.forgetTargets(player);
        level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.3, 0.6, 0.3, 0.03);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, 1.0f, 1.2f);
        if (!dying) {
            player.displayClientMessage(Component.literal(death != null ? "Seu corpo morreu! Você voltou a ser um espírito"
                    : "Você deixou o corpo").withStyle(ChatFormatting.GRAY), true);
        }
    }

    // ===== A morte do corpo =====

    // O mob morre do que matou o corpo: primeiro pelo golpe normal (quem matou, os drops e o XP). Se algo negar esse
    // golpe ou essa morte (afixos de outros mods, como os do Champions) e ele seguir de pé, a morte é forçada: a vida
    // zera e ele morre direto, sem passar pelo cálculo de dano. Se até essa morte for negada, a vida continua zerada e o
    // vanilla o derruba e tira do mundo em 1s (LivingEntity.tickDeath).
    private static void killBody(LivingEntity living, DamageSource death) {
        living.hurt(death, Float.MAX_VALUE);
        // "Não é <= 0" também pega a vida NaN, que não conta nem como viva nem como morta
        if (!(living.getHealth() <= 0.0f)) {
            living.setHealth(0.0f);
            living.die(death);
            living.setHealth(0.0f);
        }
    }

    // HIGHEST: o corpo morre no lugar dele, antes de qualquer outro mod tratar a morte. Se o espírito zerou (a morte
    // de verdade), o corpo vai junto e a morte segue normal.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SpectralForm.isFantasma(player)) {
            return;
        }
        int body = body(player);
        if (body == PhantomFantasiaRegistry.BODY_GHOST) {
            return;
        }
        DamageSource source = event.getSource();
        boolean trueDeath = GhostlyComposition.spirit(player) <= 0;
        if (!trueDeath) {
            event.setCanceled(true);
        }
        if (body == PhantomFantasiaRegistry.BODY_MOB) {
            leaveMob(player, source, trueDeath);
        } else {
            SpiritDuel.endHijack(player, source, trueDeath);
        }
    }

    // ===== Quem passa a enxergá-lo, saída e desligamento =====

    // Sempre manda, mesmo sem disfarce (o pacote vazio apaga): quem deixou de enxergá-lo (ele foi para outra dimensão, ou
    // longe) não recebeu o fim do disfarce, e o cliente dessa pessoa guardava a aparência e o nick antigos até reencontrá-lo
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            DisguisePayload.send(viewer, target, PoltergeistDisguise.of(target));
        }
    }

    // Saindo do jogo num mob, o corpo fica guardado com ele (stowBody): ao entrar de novo, ele volta ao mesmo corpo
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CHANNELING.remove(player.getUUID());
            PENDING.remove(player.getUUID());
            LAST_PRESS.remove(player.getUUID());
            stowBody(player);
        }
    }

    // As recargas são do relógio do mundo: num jogo sozinho, o mundo seguinte começa com o relógio do zero, então nada
    // pode passar de um para o outro (era assim que a recarga chegava a passar de 1200s)
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHANNELING.clear();
        PENDING.clear();
        for (UUID uuid : List.copyOf(MOB_BODIES.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            // Antes de o servidor salvar os jogadores: o corpo vai salvo junto
            if (player != null) {
                stowBody(player);
            }
        }
        MOB_BODIES.clear();
        COOLDOWN_ENDS.clear();
        COOLDOWN_PHASE.clear();
        SKILL.clear();
        LAST_PRESS.clear();
    }

    // ===== Modificadores (mesmo padrão da Assombração Subterrânea) =====

    static void setBody(ServerPlayer player, int body) {
        setState(player, PhantomFantasiaRegistry.BODY, BODY_ID, body);
    }

    static void setState(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, int value) {
        if (value == 0) {
            removeModifier(player, attribute, id);
        } else {
            setModifier(player, attribute, id, value, AttributeModifier.Operation.ADD_VALUE);
        }
    }

    static double baseValue(ServerPlayer player, Holder<Attribute> attribute) {
        AttributeInstance instance = player.getAttribute(attribute);
        return instance == null ? 0 : instance.getBaseValue();
    }

    static void setModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount,
                            AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(id);
        if (current == null || current.amount() != amount || current.operation() != operation) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    static void removeModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
