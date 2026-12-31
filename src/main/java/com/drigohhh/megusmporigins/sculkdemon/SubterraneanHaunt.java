package com.drigohhh.megusmporigins.sculkdemon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Assombração Subterrânea: o poder do NeoOrigins só roda /megusmp_origins_burrow; daqui para frente é o MeguSMP Origins.
// O Sculk Demon "mergulha" no chão escuro como uma toupeira. Na prática ele fica na superfície, forçado à pose de
// rastejar (câmera rente ao chão, cabe em vãos de 1 bloco), invisível para os outros, sem som e sem vibrações
// (sensores de sculk, Wardens e a Audição Aguçada não o percebem), ignorado pelos mobs, mais rápido, sem pulo e
// subindo degraus de até 1 bloco. Submerso não ataca, não usa itens e não mexe em blocos.
// Só mergulha em chão escuro e fora do sol; a luz, o sol ou a água o arrancam do chão. Sai ao usar de novo, ao levar
// dano ou depois de 20s (30s no ArchWarden). Recarga de 10s.
// Se mexendo, o chão estoura em pedaços e colunas de poeira bem visíveis para quem está em volta (o "tell": dá para
// seguir o rastro dele debaixo da terra; ele mesmo só vê um rastro leve); sobre sculk não solta nada e enxerga até 32
// blocos.
// Os clientes sabem do estado pelo atributo megusmp_origins:burrowed (1 = submerso, 2 = submerso sobre sculk).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SubterraneanHaunt {
    private static final int MAX_TICKS = 20 * 20;
    // ArchWarden: até 30s submersa
    private static final int ARCHWARDEN_MAX_TICKS = 30 * 20;
    private static final int COOLDOWN_TICKS = 10 * 20;
    // Luz máxima no lugar (céu escurecido pela hora do dia + luz de blocos) para o chão contar como escuro
    private static final int MAX_DARK_LIGHT = 7;
    private static final int LIGHT_CHECK_INTERVAL = 10;
    // Raio em que os mobs que já o miravam esquecem dele ao mergulhar (e a cada segundo submerso)
    private static final double AGGRO_DROP_RANGE = 48.0;
    // Submerso: velocidade de rastejar igual à de andar, e +50% em cima disso
    private static final double CRAWL_SPEED = 1.0;
    private static final double SPEED_BONUS = 0.5;
    private static final double STEP_HEIGHT = 1.0;
    // O rastro a cada tick em movimento: pedaços do bloco e colunas de poeira para os outros, poucos pedaços para ele
    private static final int TRAIL_CHUNKS = 6;
    private static final int TRAIL_DUST = 2;
    private static final int SELF_TRAIL_CHUNKS = 2;

    private static final ResourceLocation STATE_ID = id("burrow_state");
    private static final ResourceLocation SPEED_ID = id("burrow_speed");
    private static final ResourceLocation CRAWL_ID = id("burrow_crawl");
    private static final ResourceLocation JUMP_ID = id("burrow_jump");
    private static final ResourceLocation STEP_ID = id("burrow_step");
    // Marca nos dados do jogador enquanto ele está submerso: se o servidor cair no meio, o login desfaz o que ficou salvo
    private static final String SAVED_TAG = "megusmp_origins_burrow";

    private static final Map<UUID, Burrow> BURROWED = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();

    private SubterraneanHaunt() {}

    private static final class Burrow {
        private final long startedAt;
        private final boolean wasSilent;
        private final boolean addedInvisibility;
        private boolean onSculk;

        private Burrow(long startedAt, boolean wasSilent, boolean addedInvisibility) {
            this.startedAt = startedAt;
            this.wasSilent = wasSilent;
            this.addedInvisibility = addedInvisibility;
        }
    }

    // Vale nos dois lados: o atributo é sincronizado com todos os jogadores por perto
    // O tempo máximo submersa: 20s, ou 30s no ArchWarden
    private static int maxTicks(Player player) {
        return CorruptedHeart.isArchWarden(player) ? ARCHWARDEN_MAX_TICKS : MAX_TICKS;
    }

    public static boolean isBurrowed(Player player) {
        return burrowLevel(player) > 0;
    }

    public static int burrowLevel(Player player) {
        return (int) player.getAttributeValue(SculkDemonRegistry.BURROWED);
    }

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_burrow")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    toggle(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void toggle(ServerPlayer player) {
        if (BURROWED.containsKey(player.getUUID())) {
            emerge(player, true);
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Assombração Subterrânea em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        if (!player.onGround()) {
            player.displayClientMessage(Component.literal("Você precisa estar no chão para mergulhar"), true);
            return;
        }
        if (!isDarkGround(player)) {
            player.displayClientMessage(Component.literal("O chão aqui é claro demais para mergulhar"), true);
            return;
        }
        submerge(player);
    }

    private static void submerge(ServerPlayer player) {
        boolean addInvisibility = !player.hasEffect(MobEffects.INVISIBILITY);
        Burrow burrow = new Burrow(player.level().getGameTime(), player.isSilent(), addInvisibility);
        burrow.onSculk = isOnSculk(player);
        BURROWED.put(player.getUUID(), burrow);

        CompoundTag saved = new CompoundTag();
        saved.putBoolean("WasSilent", burrow.wasSilent);
        saved.putBoolean("AddedInvisibility", addInvisibility);
        player.getPersistentData().put(SAVED_TAG, saved);

        // Some do mundo: sem som de passos e sem sombra/IA de mira (a invisibilidade vanilla); o corpo e a armadura
        // somem no cliente dos outros (SubterraneanHauntClient)
        player.setSilent(true);
        if (addInvisibility) {
            player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, maxTicks(player) + 20, 0, false, false, false));
        }
        player.setForcedPose(Pose.SWIMMING);
        applyMovement(player);
        setState(player, burrow.onSculk ? 2 : 1);

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.PLAYERS, 1.0f, 1.0f);
        groundParticles(level, player, 20);
        dropAggro(level, player);
    }

    // Volta à superfície. Saindo normalmente (tecla, dano, tempo, luz) tem som, partículas e a recarga começa;
    // na morte, saída do servidor ou troca de dimensão só desfaz o estado.
    private static void emerge(ServerPlayer player, boolean surfaced) {
        Burrow burrow = BURROWED.remove(player.getUUID());
        if (burrow == null) {
            return;
        }
        restore(player, burrow.wasSilent, burrow.addedInvisibility);
        if (!surfaced) {
            return;
        }

        startCooldown(player);
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SCULK_CLICKING_STOP, SoundSource.PLAYERS, 1.0f, 1.0f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.0f, 0.7f);
        groundParticles(level, player, 30);
    }

    private static void restore(ServerPlayer player, boolean wasSilent, boolean addedInvisibility) {
        player.getPersistentData().remove(SAVED_TAG);
        player.setForcedPose(null);
        player.setSilent(wasSilent);
        if (addedInvisibility) {
            player.removeEffect(MobEffects.INVISIBILITY);
        }
        removeModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
        removeModifier(player, Attributes.SNEAKING_SPEED, CRAWL_ID);
        removeModifier(player, Attributes.JUMP_STRENGTH, JUMP_ID);
        removeModifier(player, Attributes.STEP_HEIGHT, STEP_ID);
        removeModifier(player, SculkDemonRegistry.BURROWED, STATE_ID);
    }

    // Mobs que já o miravam esquecem dele (o alvo comum e o alvo de ataque dos mobs com "cérebro", como piglins e
    // Wardens). Novas miras são barradas em onChangeTarget. Também usado pelo Pinóquio petrificado e em forma de coração.
    public static void dropAggro(ServerLevel level, ServerPlayer player) {
        for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(AGGRO_DROP_RANGE))) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
            // isMemoryValue e não getMemory: getMemory lança exceção nos mobs cujo cérebro não registra essa memória
            if (mob.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, player)) {
                mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    // Nenhum mob consegue escolhê-lo como alvo enquanto ele está submerso
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player && BURROWED.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Burrow>> it = BURROWED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Burrow> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
            }
        }
        // Cópia: emerge() tira jogadores do mapa no meio da volta
        for (Map.Entry<UUID, Burrow> entry : Map.copyOf(BURROWED).entrySet()) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                tickBurrowed(player, entry.getValue());
            }
        }
    }

    private static void tickBurrowed(ServerPlayer player, Burrow burrow) {
        long elapsed = player.level().getGameTime() - burrow.startedAt;
        if (elapsed >= maxTicks(player) || player.isInWater()) {
            emerge(player, true);
            return;
        }
        if (elapsed % LIGHT_CHECK_INTERVAL == 0 && !isDarkGround(player)) {
            emerge(player, true);
            player.displayClientMessage(Component.literal("A luz te arrancou do chão!").withStyle(ChatFormatting.GOLD), true);
            return;
        }

        boolean onSculk = isOnSculk(player);
        if (onSculk != burrow.onSculk) {
            burrow.onSculk = onSculk;
            setState(player, onSculk ? 2 : 1);
        }

        // O "tell": o rastro no chão enquanto ele se move (sobre sculk, nada)
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        if (dx * dx + dz * dz > 1.0E-4) {
            trailParticles(player.serverLevel(), player);
        }

        if (elapsed % 20 == 0) {
            dropAggro(player.serverLevel(), player);
            int seconds = (int) ((maxTicks(player) - elapsed + 19) / 20);
            player.displayClientMessage(Component.literal("Submersa... " + seconds + "s").withStyle(ChatFormatting.DARK_AQUA), true);
        }
    }

    // Chão escuro: luz baixa onde ele está e fora do sol (dia, céu aberto e tempo limpo)
    private static boolean isDarkGround(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        boolean inSun = level.isDay() && level.canSeeSky(pos) && !level.isRaining();
        return !inSun && level.getMaxLocalRawBrightness(pos) <= MAX_DARK_LIGHT;
    }

    // Sobre um tapete de sculk: o bloco embaixo dele, ou uma veia de sculk no próprio bloco
    private static boolean isOnSculk(ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        return player.level().getBlockState(pos).is(SculkDemonRegistry.SCULK_HEAL_BLOCKS)
                || player.level().getBlockState(pos.below()).is(SculkDemonRegistry.SCULK_HEAL_BLOCKS);
    }

    // Partículas do bloco em que ele está pisando, como as da corrida vanilla (ao mergulhar e ao sair). Sobre sculk não
    // sai nada.
    private static void groundParticles(ServerLevel level, ServerPlayer player, int count) {
        BlockState ground = trailGround(level, player);
        if (ground == null) {
            return;
        }
        double spread = player.getBbWidth() * 0.5;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), player.getX(), player.getY() + 0.1,
                player.getZ(), count, spread, 0.0, spread, 0.15);
    }

    // O rastro em movimento: para quem está em volta, o chão estoura em pedaços e colunas de poeira (as da maça) do
    // bloco por onde ele passa, para dar para segui-lo debaixo da terra. Ele mesmo só vê poucos pedaços: com a câmera
    // rente ao chão, a poeira taparia a visão dele.
    private static void trailParticles(ServerLevel level, ServerPlayer player) {
        BlockState ground = trailGround(level, player);
        if (ground == null) {
            return;
        }
        BlockParticleOption chunks = new BlockParticleOption(ParticleTypes.BLOCK, ground);
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.DUST_PILLAR, ground);
        double x = player.getX();
        double y = player.getY() + 0.1;
        double z = player.getZ();
        double spread = player.getBbWidth() * 0.5;
        for (ServerPlayer viewer : level.players()) {
            if (viewer == player) {
                level.sendParticles(viewer, chunks, false, x, y, z, SELF_TRAIL_CHUNKS, spread, 0.0, spread, 0.15);
            } else {
                level.sendParticles(viewer, chunks, false, x, y, z, TRAIL_CHUNKS, spread, 0.05, spread, 0.25);
                level.sendParticles(viewer, dust, false, x, y, z, TRAIL_DUST, spread, 0.0, spread, 0.0);
            }
        }
    }

    // O bloco que solta as partículas, ou nenhum (ar, ou sculk embaixo dele)
    @Nullable
    private static BlockState trailGround(ServerLevel level, ServerPlayer player) {
        BlockState ground = level.getBlockState(player.getOnPos());
        if (ground.isAir() || ground.is(SculkDemonRegistry.SCULK_HEAL_BLOCKS) || isOnSculk(player)) {
            return null;
        }
        return ground;
    }

    private static void applyMovement(ServerPlayer player) {
        setModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        // A pose de rastejar usa a velocidade de agachar (0,3 no vanilla): sobe para a de andar
        double crawl = valueWithout(player, Attributes.SNEAKING_SPEED, CRAWL_ID);
        setModifier(player, Attributes.SNEAKING_SPEED, CRAWL_ID, Math.max(0, CRAWL_SPEED - crawl), AttributeModifier.Operation.ADD_VALUE);
        setModifier(player, Attributes.JUMP_STRENGTH, JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        // Degrau de exatamente 1 bloco, qualquer que seja o degrau atual (a Forma Alongada aumenta o dele)
        double step = valueWithout(player, Attributes.STEP_HEIGHT, STEP_ID);
        if (step > 0) {
            setModifier(player, Attributes.STEP_HEIGHT, STEP_ID, STEP_HEIGHT / step - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
    }

    private static void setState(ServerPlayer player, int state) {
        setModifier(player, SculkDemonRegistry.BURROWED, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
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

    private static void startCooldown(ServerPlayer player) {
        COOLDOWN_ENDS.put(player.getUUID(), player.level().getGameTime() + COOLDOWN_TICKS);
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : Math.max(0, end - player.level().getGameTime());
    }

    // O relógio acima da fome: os 20s máximos submerso em laranja e depois os 10s de recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        Burrow burrow = BURROWED.get(player.getUUID());
        int maxTicks = maxTicks(player);
        long activeEnd = burrow != null && burrow.startedAt + maxTicks > now ? burrow.startedAt + maxTicks : 0L;
        SkillClocks.sync(player, SkillClock.BURROW, CorruptedHeart.hasCorruptedHeart(player), activeEnd, maxTicks,
                0L, 0, now + remainingCooldown(player), COOLDOWN_TICKS);
    }

    // Qualquer dano (inclusive o que só tirou corações de absorção) o tira do chão
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && BURROWED.containsKey(player.getUUID())
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            emerge(player, true);
        }
    }

    // HIGHEST: cancela as vibrações dele antes de chegarem a sensores, Wardens e à Audição Aguçada
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onGameEvent(VanillaGameEvent event) {
        if (event.getContext().sourceEntity() instanceof ServerPlayer player && BURROWED.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    // Submerso não ataca, não usa itens e não mexe em blocos (nos dois lados, para o cliente nem tentar)
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        cancelIfBurrowed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfBurrowed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        cancelIfBurrowed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        cancelIfBurrowed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        cancelIfBurrowed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        cancelIfBurrowed(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        cancelIfBurrowed(event.getPlayer(), event);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancelIfBurrowed(player, event);
        }
    }

    private static void cancelIfBurrowed(Player player, ICancellableEvent event) {
        if (player != null && isBurrowed(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            emerge(player, false);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            emerge(player, false);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            emerge(player, false);
        }
    }

    // Se o servidor caiu com ele submerso, o silêncio e a invisibilidade ficaram salvos no jogador: desfaz aqui
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().contains(SAVED_TAG)) {
            CompoundTag saved = player.getPersistentData().getCompound(SAVED_TAG);
            restore(player, saved.getBoolean("WasSilent"), saved.getBoolean("AddedInvisibility"));
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
