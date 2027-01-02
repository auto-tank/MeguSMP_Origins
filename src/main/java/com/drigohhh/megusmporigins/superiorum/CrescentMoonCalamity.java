package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.entity.superiorum.MoonVortexEntity;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.skyborn.Skyborn;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.WeaponSkills;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Go no Kata: Calamidade: Lua Crescente do Céu (tecla 4 do Superior Um; o poder do NeoOrigins só roda
// /megusmp_origins_crescent_moon). De dia ou de noite. Uma explosão de cortes em 360° em volta do ponto onde ela usou
// (MoonVortexEntity), até RADIUS blocos:
// - HITS golpes, um a cada HIT_INTERVAL ticks, cada um de meio coração verdadeiro (o tipo crescent_moon ignora a
//   armadura e os encantamentos de proteção) em todo inimigo no alcance (de -2 a +5 blocos da altura dela);
// - os encantamentos da arma na mão ao usar (WeaponSkills) contam como os de um golpe só, somando os HITS: o dano a mais
//   é dividido entre eles (inteiro em cada um, uma Afiação V viraria 42 de dano verdadeiro), e a Repulsão, o Aspecto
//   Flamejante e os outros vão no primeiro;
// - no primeiro golpe em cada um: Cegueira 5s e Wither 3s;
// - cada golpe empurra para fora (e um pouco para cima), como uma ventania: no fim, quem estava perto foi arremessado
//   longe (a resistência a repulsão conta);
// - um anel que se abre a cada golpe corta os blocos da tag megusmp_origins:crescent_moon_breakable (madeira de
//   construção, vidro e pedregulho) num disco de RADIUS blocos, de 1 bloco abaixo dos pés até 4 acima. Os blocos dropam
//   como se ela os quebrasse com a mão (o vidro não dropa nada, como no vanilla); áreas protegidas (FTB Chunks) ficam
//   inteiras (Skyborn.canBreak), e blocos com inventário nunca são cortados.
// Recarga: COOLDOWN_TICKS (30s) desde o uso.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CrescentMoonCalamity {
    public static final int COOLDOWN_TICKS = 30 * 20;
    public static final int HITS = 14;
    public static final int HIT_INTERVAL = 3;
    public static final int STORM_TICKS = HITS * HIT_INTERVAL;
    private static final double RADIUS = MoonVortexEntity.RADIUS;
    private static final double BELOW = 2.0;
    private static final double ABOVE = 5.0;
    private static final float HIT_DAMAGE = 1.0f;
    private static final int BLIND_TICKS = 5 * 20;
    private static final int WITHER_TICKS = 3 * 20;
    private static final double PUSH = 0.55;
    private static final double LIFT = 0.12;
    // Blocos: de 1 abaixo dos pés até 4 acima, no máximo MAX_BLOCKS_PER_HIT por golpe (o resto do anel fica)
    private static final int BLOCK_BELOW = 1;
    private static final int BLOCK_ABOVE = 4;
    private static final int MAX_BLOCKS_PER_HIT = 400;
    static final String NAME = "Lua Crescente do Céu";

    private static final class Storm {
        final ServerLevel level;
        final Vec3 center;
        final ItemStack weapon;
        final Set<UUID> struck = new HashSet<>();
        int ticks;
        int hits;

        Storm(ServerLevel level, Vec3 center, ItemStack weapon) {
            this.level = level;
            this.center = center;
            this.weapon = weapon;
        }
    }

    // Só no servidor: a tempestade de cortes de cada jogador
    private static final Map<UUID, Storm> STORMS = new ConcurrentHashMap<>();

    private CrescentMoonCalamity() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_crescent_moon")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // O fim dos golpes (gameTime), ou 0 se ela não estiver usando
    public static long activeEnd(ServerPlayer player) {
        Storm storm = STORMS.get(player.getUUID());
        return storm == null ? 0L : player.level().getGameTime() + Math.max(1, STORM_TICKS - storm.ticks);
    }

    private static void use(ServerPlayer player) {
        if (!SuperiorUm.isSuperiorUm(player) || !SkillClocks.freshPress(player, SkillClock.CRESCENT_MOON)
                || !SuperiorUm.canAct(player) || STORMS.containsKey(player.getUUID())) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(SuperiorUmRegistry.CRESCENT_MOON_USED), COOLDOWN_TICKS, NAME)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        player.setData(SuperiorUmRegistry.CRESCENT_MOON_USED, level.getGameTime());
        Vec3 center = player.position();
        STORMS.put(player.getUUID(), new Storm(level, center, player.getMainHandItem().copy()));

        MoonVortexEntity.spawn(level, center.add(0.0, 1.0, 0.0));
        DarkSlayer.swingYamato(player);
        // O estouro de vento e o primeiro giro da lâmina
        SuperiorUm.sound(level, center, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.6f, 0.6f);
        SuperiorUm.sound(level, center, SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.4f, 0.7f);
        SuperiorUm.sound(level, center, SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f, 0.5f);
        SuperiorUm.sound(level, center, SoundEvents.ENDER_DRAGON_FLAP, 1.2f, 0.6f);
        Skyborn.farParticles(level, SuperiorUm.LILAC_DUST, center.x, center.y + 1.0, center.z, 40, 2.0, 1.0, 2.0, 0.0);
        level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, center.x, center.y + 1.0, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, center, 0.8f, 48.0);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (STORMS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, Storm>> it = STORMS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Storm> entry = it.next();
            Storm storm = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.level() != storm.level || !player.isAlive()) {
                it.remove();
                continue;
            }
            storm.ticks++;
            if (storm.ticks % HIT_INTERVAL == 0) {
                storm.hits++;
                hit(player, storm);
                cutBlocks(player, storm);
                effects(storm);
            }
            if (storm.hits >= HITS) {
                it.remove();
            }
        }
    }

    // Um golpe em todos os inimigos no alcance
    private static void hit(ServerPlayer player, Storm storm) {
        Vec3 c = storm.center;
        AABB area = new AABB(c.x - RADIUS, c.y - BELOW, c.z - RADIUS, c.x + RADIUS, c.y + ABOVE, c.z + RADIUS);
        DamageSource source = SuperiorUm.damage(player, SuperiorUm.CRESCENT_MOON_DAMAGE);
        for (LivingEntity target : storm.level.getEntitiesOfClass(LivingEntity.class, area,
                living -> SuperiorUm.isFoe(player, living))) {
            Vec3 flat = new Vec3(target.getX() - c.x, 0.0, target.getZ() - c.z);
            if (flat.lengthSqr() > RADIUS * RADIUS) {
                continue;
            }
            float enchantments = WeaponSkills.damage(player, storm.weapon, target, HIT_DAMAGE) - HIT_DAMAGE;
            if (!DarkSlayer.strike(target, source, HIT_DAMAGE + enchantments / HITS)) {
                continue;
            }
            if (storm.struck.add(target.getUUID())) {
                WeaponSkills.afterHit(player, storm.weapon, target, flat);
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0, false, true, true), player);
                target.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0, false, true, true), player);
            }
            double resistance = Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            Vec3 out = flat.lengthSqr() > 1.0E-4 ? flat.normalize()
                    : new Vec3(storm.level.random.nextDouble() - 0.5, 0.0, storm.level.random.nextDouble() - 0.5).normalize();
            target.push(out.x * PUSH * resistance, LIFT * resistance, out.z * PUSH * resistance);
            target.hurtMarked = true;
            Vec3 at = target.getBoundingBox().getCenter();
            storm.level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.2, 0.2, 0.2, 0.0);
        }
    }

    // O anel deste golpe: de onde o anterior parou até o raio de agora
    private static void cutBlocks(ServerPlayer player, Storm storm) {
        double inner = RADIUS * (storm.hits - 1) / HITS;
        double outer = RADIUS * storm.hits / HITS;
        Vec3 c = storm.center;
        BlockPos feet = BlockPos.containing(c);
        int reach = (int) Math.ceil(outer);
        int broken = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach && broken < MAX_BLOCKS_PER_HIT; dx++) {
            for (int dz = -reach; dz <= reach && broken < MAX_BLOCKS_PER_HIT; dz++) {
                double distance = Math.sqrt((feet.getX() + 0.5 - c.x + dx) * (feet.getX() + 0.5 - c.x + dx)
                        + (feet.getZ() + 0.5 - c.z + dz) * (feet.getZ() + 0.5 - c.z + dz));
                if (distance < inner || distance >= outer) {
                    continue;
                }
                for (int dy = -BLOCK_BELOW; dy <= BLOCK_ABOVE && broken < MAX_BLOCKS_PER_HIT; dy++) {
                    pos.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    if (!storm.level.isLoaded(pos)) {
                        continue;
                    }
                    BlockState state = storm.level.getBlockState(pos);
                    if (!state.is(SuperiorUm.CRESCENT_MOON_BREAKABLE) || storm.level.getBlockEntity(pos) != null
                            || !Skyborn.canBreak(player, storm.level, pos)) {
                        continue;
                    }
                    BlockPos immutable = pos.immutable();
                    if (storm.level.destroyBlock(immutable, true, player)) {
                        broken++;
                    }
                }
            }
        }
    }

    // O som de cada golpe (varridas em tons diferentes) e os cortes no ar
    private static void effects(Storm storm) {
        ServerLevel level = storm.level;
        Vec3 c = storm.center;
        float pitch = 0.6f + level.random.nextFloat() * 0.8f;
        double angle = level.random.nextDouble() * Math.PI * 2.0;
        double r = RADIUS * storm.hits / HITS * 0.6;
        Vec3 at = c.add(Math.cos(angle) * r, 1.0, Math.sin(angle) * r);
        SuperiorUm.sound(level, at, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, pitch);
        if (storm.hits % 2 == 0) {
            SuperiorUm.sound(level, c, SoundEvents.BREEZE_SHOOT, 0.8f, 0.5f + level.random.nextFloat() * 0.4f);
        }
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 8; i++) {
            double a = level.random.nextDouble() * Math.PI * 2.0;
            double d = level.random.nextDouble() * RADIUS * storm.hits / HITS;
            double x = c.x + Math.cos(a) * d;
            double z = c.z + Math.sin(a) * d;
            double y = c.y + 0.5 + level.random.nextDouble() * 3.0;
            batch.add(ParticleTypes.SWEEP_ATTACK, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
            batch.add(i % 2 == 0 ? SuperiorUm.LILAC_DUST : SuperiorUm.MOON_DUST, x, y, z, 2, 0.2, 0.2, 0.2, 0.0);
        }
        batch.send();
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        STORMS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STORMS.clear();
    }
}
