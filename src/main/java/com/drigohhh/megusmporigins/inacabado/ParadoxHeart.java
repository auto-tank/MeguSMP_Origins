package com.drigohhh.megusmporigins.inacabado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Coração do Paradoxo (3ª tecla do Inacabado Evoluído; /megusmp_origins_paradox_heart): por 15s, cada jogador que o fere
// fica ligado a ele até o fim, por mais longe que vá, e recebe de volta 1,5 vez o dano que ele de fato perdeu.
// - O que conta é o dano depois da armadura, dos encantamentos e da Resistência dele, somando o que os corações de
//   absorção seguraram: um golpe de 8 que vira 4 devolve 6. Num golpe que o mata, só a vida que ele ainda tinha.
// - O Dano Existencial (megusmp_origins:existential) chega inteiro: nada do agressor o diminui (armadura, encantamentos,
//   Resistência, escudo). Quem está intocável (criativo, Fora do Rascunho, Abyss Veil...) não o recebe.
// - Ele não ativa reflexão nem réplica nenhuma: sai SEM causador no DamageSource, então tudo que reage a quem bateu, do
//   mod ou de fora (espinhos do NeoOrigins, o Thorn Pendant do Artifacts, a maldição da Superior Um, o próprio Coração de
//   outro Inacabado), não tem a quem responder. O Parasitismo e o Dull Edge, que não olham quem bateu, o ignoram pelo
//   tipo. O crédito da morte e o combate (InCombat) são dados à mão.
// - Aliados (MediadorAllies) não são ligados nem feridos, como nas outras skills do mod.
// A devolução sai no fim do tick, e não no meio do golpe: uma skill que está percorrendo os alvos dela não pode ver o
// dono morrer no meio do laço.
// Recarga de 150s desde o uso, salva com o jogador; o relógio mostra os 15s e depois o resto dela. Morrer, sair do jogo ou
// perder a evolução encerra. Fora do Rascunho ele não pode ser manifestado, mas continua se já estava.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ParadoxHeart {
    public static final ResourceKey<DamageType> EXISTENTIAL =
            ResourceKey.create(Registries.DAMAGE_TYPE, MeguSMPOrigins.id("existential"));

    public static final int DURATION_TICKS = 15 * 20;
    public static final int COOLDOWN_TICKS = 150 * 20;
    // O dano recebido e mais metade dele
    private static final float RETURN_MULTIPLIER = 1.5f;

    private static final int HEARTBEAT_INTERVAL = 20;
    private static final int THREAD_INTERVAL = 4;
    private static final double THREAD_RANGE = 32.0;
    // O fio começa um pouco à frente dele: colado no peito, taparia a visão em primeira pessoa
    private static final double THREAD_GAP = 1.3;
    private static final ParticleOptions INK = new DustParticleOptions(new Vector3f(0.03f, 0.03f, 0.03f), 0.8f);
    private static final ParticleOptions PAPER = new DustParticleOptions(new Vector3f(0.95f, 0.95f, 0.95f), 0.8f);

    private static final class Heart {
        final long endsAt;
        final Set<UUID> linked = new LinkedHashSet<>();
        // A vida e a absorção dele logo antes do golpe que está sendo aplicado
        float lifeBefore;

        Heart(long endsAt) {
            this.endsAt = endsAt;
        }
    }

    private record Return(ServerPlayer owner, UUID attacker, float damage) {}

    // Só no servidor
    private static final Map<UUID, Heart> HEARTS = new HashMap<>();
    // O que os golpes deste tick vão devolver
    private static final List<Return> RETURNS = new ArrayList<>();

    private ParadoxHeart() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isEvolved(Player player) {
        return player.getAttributeValue(InacabadoRegistry.INACABADO_EVOLVED) > 0;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_paradox_heart")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    tryUse(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void tryUse(ServerPlayer player) {
        // Com o Coração batendo, a tecla não faz nada
        if (!isEvolved(player) || !SkillClocks.freshPress(player, SkillClock.PARADOX_HEART)
                || HEARTS.containsKey(player.getUUID())
                || SkillClocks.refuseIfCooling(player, player.getData(InacabadoRegistry.PARADOX_HEART_USED),
                COOLDOWN_TICKS, "Coração do Paradoxo")) {
            return;
        }
        if (OutOfDraft.isActive(player)) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.paradox_heart.cannot")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long now = player.level().getGameTime();
        player.setData(InacabadoRegistry.PARADOX_HEART_USED, now);
        HEARTS.put(player.getUUID(), new Heart(now + DURATION_TICKS));

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                SoundSource.PLAYERS, 2.0f, 1.3f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_PREPARE_MIRROR,
                SoundSource.PLAYERS, 1.0f, 0.6f);
        ParticleBatch batch = new ParticleBatch(level);
        batch.add(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.3, 0.5, 0.3, 0.05);
        batch.add(ParticleTypes.WHITE_ASH, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.5, 0.7, 0.5, 0.02);
        ring(batch, player, 2.0);
        batch.send();
    }

    // ===== O golpe =====

    // LOWEST: o último a ver a vida dele antes de o dano entrar
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        Heart heart = HEARTS.get(event.getEntity().getUUID());
        if (heart != null) {
            heart.lifeBefore = event.getEntity().getHealth() + event.getEntity().getAbsorptionAmount();
        }
    }

    @SubscribeEvent
    public static void onDamagePost(LivingDamageEvent.Post event) {
        Heart heart = HEARTS.get(event.getEntity().getUUID());
        if (heart == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(event.getSource().getEntity() instanceof ServerPlayer attacker) || attacker == player
                || MediadorAllies.isAlly(player, attacker)) {
            return;
        }
        float received = Math.min(heart.lifeBefore,
                event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION));
        if (received <= 0.0f) {
            return;
        }
        if (heart.linked.add(attacker.getUUID())) {
            attacker.displayClientMessage(Component.translatable("message.megusmp_origins.paradox_heart.linked",
                    player.getDisplayName()).withStyle(ChatFormatting.WHITE), true);
            attacker.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0f, 1.3f);
        }
        RETURNS.add(new Return(player, attacker.getUUID(), received * RETURN_MULTIPLIER));
    }

    private static void giveBack(MinecraftServer server, Return back) {
        ServerPlayer attacker = server.getPlayerList().getPlayer(back.attacker());
        if (attacker == null || !attacker.isAlive()) {
            return;
        }
        ServerPlayer owner = back.owner();
        Holder<DamageType> type = attacker.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(EXISTENTIAL);
        // O crédito, se ele morrer: como num golpe comum, quem feriu por último
        attacker.setLastHurtByPlayer(owner);
        attacker.setLastHurtByMob(owner);
        // Não protege o agressor do próximo golpe, nem tira a proteção que ele já tinha
        int invulnerable = attacker.invulnerableTime;
        boolean hurt = attacker.hurt(new DamageSource(type), back.damage());
        attacker.invulnerableTime = invulnerable;
        // Vivo, o crédito fica só no setLastHurtByMob, que o jogo esquece em 5s (o de jogador duraria horas)
        if (attacker.isAlive()) {
            attacker.setLastHurtByPlayer(null);
        }
        if (!hurt) {
            return;
        }
        InCombat.hit(attacker, new DamageSource(type, owner));

        ServerLevel level = attacker.serverLevel();
        level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                SoundSource.PLAYERS, 1.0f, 0.5f);
        ParticleBatch batch = new ParticleBatch(level);
        batch.add(ParticleTypes.SQUID_INK, attacker.getX(), attacker.getY() + 1.0, attacker.getZ(), 10, 0.2, 0.4, 0.2, 0.04);
        batch.add(PAPER, attacker.getX(), attacker.getY() + 1.0, attacker.getZ(), 10, 0.3, 0.5, 0.3, 0.0);
        batch.send();
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!RETURNS.isEmpty()) {
            List<Return> returns = List.copyOf(RETURNS);
            RETURNS.clear();
            returns.forEach(back -> giveBack(server, back));
        }
        for (UUID id : List.copyOf(HEARTS.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                HEARTS.remove(id);
                continue;
            }
            Heart heart = HEARTS.get(id);
            long left = heart.endsAt - player.level().getGameTime();
            if (left <= 0 || player.isDeadOrDying() || !isEvolved(player)) {
                HEARTS.remove(id);
                end(player, heart);
            } else {
                beat(player, heart, DURATION_TICKS - left);
            }
        }
    }

    private static void end(ServerPlayer player, Heart heart) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                SoundSource.PLAYERS, 1.0f, 1.4f);
        for (UUID id : heart.linked) {
            ServerPlayer attacker = player.server.getPlayerList().getPlayer(id);
            if (attacker != null) {
                attacker.displayClientMessage(Component.translatable("message.megusmp_origins.paradox_heart.unlinked",
                        player.getDisplayName()).withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    // Um traço preto e um branco girando em volta dele, a batida a cada segundo e o fio até cada agressor ligado. Nada
    // disso aparece enquanto ele estiver Fora do Rascunho (nem o fio até quem sumiu): denunciaria onde ele está
    private static void beat(ServerPlayer player, Heart heart, long elapsed) {
        if (isHidden(player)) {
            return;
        }
        ParticleBatch batch = new ParticleBatch(player.serverLevel());
        if (elapsed % 2 == 0) {
            double angle = elapsed * 0.3;
            double rise = Math.sin(elapsed * 0.1) * 0.4;
            double x = Math.cos(angle) * 1.1;
            double z = Math.sin(angle) * 1.1;
            batch.add(INK, player.getX() + x, player.getY() + 0.7 + rise, player.getZ() + z, 1, 0.0, 0.0, 0.0, 0.0);
            batch.add(PAPER, player.getX() - x, player.getY() + 0.7 - rise, player.getZ() - z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        if (elapsed % HEARTBEAT_INTERVAL == 0) {
            ring(batch, player, 1.2);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                    SoundSource.PLAYERS, 0.8f, 1.3f);
        }
        if (elapsed % THREAD_INTERVAL == 0) {
            for (UUID id : heart.linked) {
                ServerPlayer attacker = player.server.getPlayerList().getPlayer(id);
                if (attacker != null && attacker.isAlive() && !attacker.isSpectator() && !isHidden(attacker)
                        && attacker.level() == player.level()
                        && attacker.distanceToSqr(player) <= THREAD_RANGE * THREAD_RANGE) {
                    thread(batch, chest(player), chest(attacker));
                }
            }
        }
        batch.send();
    }

    private static boolean isHidden(ServerPlayer player) {
        return player.hasEffect(InacabadoRegistry.OUT_OF_DRAFT) || player.hasEffect(AbysswalkerRegistry.ABYSS_VEIL);
    }

    private static Vec3 chest(ServerPlayer player) {
        return player.position().add(0.0, player.getBbHeight() * 0.65, 0.0);
    }

    // Um tracejado de tinta e papel
    private static void thread(ParticleBatch batch, Vec3 from, Vec3 to) {
        double length = from.distanceTo(to);
        int points = Mth.clamp((int) (length * 2.0), 4, 48);
        for (int i = 1; i < points; i++) {
            double along = (double) i / points;
            if (along * length < THREAD_GAP) {
                continue;
            }
            Vec3 at = from.lerp(to, along);
            batch.add(i % 2 == 0 ? INK : PAPER, at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0.0);
        }
    }

    private static void ring(ParticleBatch batch, ServerPlayer player, double radius) {
        int points = (int) (radius * 14);
        for (int i = 0; i < points; i++) {
            double angle = i * Mth.TWO_PI / points;
            batch.add(i % 2 == 0 ? INK : PAPER, player.getX() + Math.cos(angle) * radius, player.getY() + 0.15,
                    player.getZ() + Math.sin(angle) * radius, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    // O relógio acima da fome: os 15s do Coração em laranja e depois o resto dos 150s em cinza
    public static void syncClock(ServerPlayer player) {
        Heart heart = HEARTS.get(player.getUUID());
        long used = player.getData(InacabadoRegistry.PARADOX_HEART_USED);
        SkillClocks.sync(player, SkillClock.PARADOX_HEART, isEvolved(player), heart == null ? 0L : heart.endsAt,
                DURATION_TICKS, 0L, 0, used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS - DURATION_TICKS);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Heart heart = HEARTS.remove(event.getEntity().getUUID());
        if (heart != null && event.getEntity() instanceof ServerPlayer player) {
            end(player, heart);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        HEARTS.clear();
        RETURNS.clear();
    }
}
