package com.drigohhh.megusmporigins.megalodon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Rei dos Mares (tecla 2 do Megalodon; o poder do NeoOrigins só roda /megusmp_origins_sea_king): molhado (na água ou na
// chuva/neve, Megalodon.isWet), o giro do Riptide III na direção da mira, sem tridente na mão: o mesmo impulso, o mesmo
// giro (acerta quem ele atravessar com o dano do tridente, como o vanilla, menos os aliados) e o mesmo som.
// Sem recarga: só não sai mais de um a cada MIN_GAP ticks, o tempo que o vanilla pede de carga para cada Riptide. Depois
// dele, a próxima queda não dá dano (Megalodon.markDashed). Os efeitos de quem está molhado ficam em Megalodon.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SeaKing {
    // A força do Riptide III (encantamento riptide: 1,5 + 0,75 por nível acima do I)
    private static final double STRENGTH = 3.0;
    private static final int SPIN_TICKS = 20;
    private static final float SPIN_DAMAGE = 8.0f;
    // No chão, o vanilla o levanta antes do giro: aqui, um empurrão para cima
    private static final double GROUND_LIFT = 0.5;
    private static final int MIN_GAP = 10;

    // Só no servidor: gameTime do último dash
    private static final Map<UUID, Long> LAST_DASH = new HashMap<>();

    private SeaKing() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_sea_king")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Megalodon.isMegalodon(player) || !SkillClocks.freshPress(player, SkillClock.SEA_KING)
                || player.isSpectator() || player.isDeadOrDying() || player.isPassenger()
                || PlayerReviveCompat.isDowned(player)) {
            return;
        }
        if (!Megalodon.isWet(player)) {
            player.displayClientMessage(Component.literal("Rei dos Mares: só na água, na chuva ou na neve")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long now = player.level().getGameTime();
        Long last = LAST_DASH.get(player.getUUID());
        if (last != null && now - last < MIN_GAP) {
            return;
        }
        LAST_DASH.put(player.getUUID(), now);
        Vec3 push = player.getViewVector(1.0f).normalize().scale(STRENGTH);
        if (player.onGround()) {
            push = push.add(0.0, GROUND_LIFT, 0.0);
        }
        player.push(push.x, push.y, push.z);
        player.hurtMarked = true;
        player.startAutoSpinAttack(SPIN_TICKS, SPIN_DAMAGE, new ItemStack(Items.TRIDENT));
        Megalodon.markDashed(player);
        player.level().playSound(null, player, SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        player.serverLevel().sendParticles(player.isUnderWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH,
                player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ(), 20,
                player.getBbWidth() * 0.5, player.getBbHeight() * 0.3, player.getBbWidth() * 0.5, 0.1);
    }

    // O giro da skill não fere os aliados (time do FTB Teams): encostar num deles só encerra o giro
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAutoSpinAttack()) {
            return;
        }
        Long last = LAST_DASH.get(player.getUUID());
        if (last != null && player.level().getGameTime() - last <= SPIN_TICKS && MediadorAllies.isAlly(player, event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_DASH.remove(event.getEntity().getUUID());
    }
}
