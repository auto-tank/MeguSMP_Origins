package com.drigohhh.megusmporigins.maskeman;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.maskeman.Masks.Mask;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

// Abaixo às Máscaras: o Maskeman sem nenhuma máscara no rosto (o modo base), com a elegância e o ofício de sempre.
// Basta colocar qualquer máscara para tudo isso parar de valer.
// - Não come nem bebe (nem bolo) com qualquer jogador ou criatura a 10 blocos: comer na frente dos outros é deselegante.
//   Se alguém chega no meio, ele para.
// - A farinha de osso que ele usa vale por duas: a segunda aplicação vem logo depois da vanilla, no mesmo lugar (antes
//   dela, o vanilla desfaria o crescimento extra, porque usa o estado do bloco de antes).
// - Embaixo d'água quebra blocos na velocidade normal: sem a lentidão da água nem a de estar boiando.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class BareFace {
    private static final double COMPANY_RADIUS = 10.0;
    // A lentidão vanilla de quebrar blocos fora do chão
    private static final float AIRBORNE_PENALTY = 5.0f;
    private static final int GROWTH_PARTICLES = 15;

    private record PendingBonemeal(ServerLevel level, BlockPos pos) {}

    // As segundas aplicações deste tick (só no servidor)
    private static final List<PendingBonemeal> PENDING_BONEMEAL = new ArrayList<>();

    private BareFace() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static boolean isBareFaced(Player player) {
        return Masks.isMaskeman(player) && Masks.mask(player) == Mask.NONE;
    }

    // ===== Comer na frente dos outros =====

    @SubscribeEvent
    public static void onUseStart(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player && isEatingOrDrinking(event.getItem()) && hasCompany(player)) {
            event.setCanceled(true);
            refuse(player);
        }
    }

    // Alguém chegou no meio: ele para de comer
    @SubscribeEvent
    public static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof Player player && isEatingOrDrinking(event.getItem()) && hasCompany(player)) {
            event.setCanceled(true);
            refuse(player);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Block block = event.getLevel().getBlockState(event.getPos()).getBlock();
        if ((block instanceof CakeBlock || block instanceof CandleCakeBlock) && hasCompany(event.getEntity())) {
            event.setUseBlock(TriState.FALSE);
            refuse(event.getEntity());
        }
    }

    private static boolean isEatingOrDrinking(ItemStack stack) {
        UseAnim animation = stack.getUseAnimation();
        return animation == UseAnim.EAT || animation == UseAnim.DRINK;
    }

    // Sem máscara e com algum jogador ou criatura a 10 blocos
    private static boolean hasCompany(Player player) {
        if (!isBareFaced(player)) {
            return false;
        }
        AABB area = player.getBoundingBox().inflate(COMPANY_RADIUS);
        return !player.level().getEntitiesOfClass(LivingEntity.class, area, entity -> entity != player && entity.isAlive()
                && player.distanceToSqr(entity) <= COMPANY_RADIUS * COMPANY_RADIUS
                && (entity instanceof Mob || (entity instanceof Player other && !other.isSpectator()))).isEmpty();
    }

    private static void refuse(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.literal("Não é elegante comer na frente dos outros"), true);
        }
    }

    // ===== Farinha de osso =====

    @SubscribeEvent
    public static void onBonemeal(BonemealEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getPlayer() instanceof ServerPlayer player
                && isBareFaced(player) && event.isValidBonemealTarget()) {
            PENDING_BONEMEAL.add(new PendingBonemeal(level, event.getPos().immutable()));
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING_BONEMEAL.isEmpty()) {
            return;
        }
        for (PendingBonemeal pending : List.copyOf(PENDING_BONEMEAL)) {
            ServerLevel level = pending.level();
            BlockPos pos = pending.pos();
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof BonemealableBlock block && block.isValidBonemealTarget(level, pos, state)) {
                if (block.isBonemealSuccess(level, level.random, pos, state)) {
                    block.performBonemeal(level, level.random, pos, state);
                }
                level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, pos, GROWTH_PARTICLES);
            }
        }
        PENDING_BONEMEAL.clear();
    }

    // ===== Embaixo d'água =====

    // Desfaz as duas lentidões vanilla de quem quebra blocos com a cabeça na água (nos dois lados, como a própria conta)
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (!isBareFaced(player) || !player.isEyeInFluid(FluidTags.WATER)) {
            return;
        }
        float submerged = (float) player.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
        float speed = event.getNewSpeed();
        if (submerged > 0.0f && submerged < 1.0f) {
            speed /= submerged;
        }
        if (!player.onGround()) {
            speed *= AIRBORNE_PENALTY;
        }
        event.setNewSpeed(speed);
    }
}
