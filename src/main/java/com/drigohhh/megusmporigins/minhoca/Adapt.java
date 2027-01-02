package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.network.WormWheelPayload;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

// Adaptar... (skill 1 da Minhoca Cósmica; o poder do NeoOrigins só roda /megusmp_origins_adapt): abre a roda com todas as
// formas (client/WormWheelScreen). Escolher uma manda o WormChoicePayload, e o servidor confere tudo de novo aqui.
// - A recarga é uma só para todas: a forma ESCOLHIDA diz quanto tempo ele espera até poder trocar de novo. A revisão
//   somou 30s em todas (a Cósmica, que não tinha recarga, fica com 30s).
// - Aquática: não no Nether (nem em outra dimensão tão quente quanto ele). Deserta: não em combate com jogadores.
//   Infernal: só a partir do nível 10.
// - Debaixo da terra não dá para trocar: ele ficaria preso dentro dos blocos.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Adapt {
    private static final int SECOND = 20;
    private static final int REVIEW_EXTRA = 30 * SECOND;
    // A maior recarga possível (Deserta, Infernal fora do calor e Espacial do nível 25), para o StoredTimes
    public static final int LONGEST_COOLDOWN = 5 * 60 * SECOND + REVIEW_EXTRA;

    private static final KeyPress KEY = new KeyPress();

    private Adapt() {}

    // O estágio em que cada forma se abre
    public static int minStage(WormForm form) {
        return form == WormForm.INFERNAL ? 2 : 0;
    }

    private static int cooldown(ServerPlayer player, WormForm form, int stage) {
        int seconds = switch (form) {
            case COSMIC -> 0;
            case AQUATIC -> 3 * 60 - (stage >= 1 ? 20 : 0);
            case DESERT -> 5 * 60 - (stage >= 1 ? 20 : 0);
            case INFERNAL -> InfernalForm.isHot(player.level()) ? 60 : 5 * 60;
            case SPATIAL -> stage >= 5 ? 5 * 60 : 2 * 60;
        };
        return seconds * SECOND + REVIEW_EXTRA;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_adapt")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    openWheel(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
        // Para admins: zera as recargas da minhoca (a da roda e as do Instinto) e esquece os catalisadores que não
        // existem mais no mundo
        event.getDispatcher().register(Commands.literal("megusmp_origins_worm_reset")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
                    ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
                    player.setData(MinhocaRegistry.ADAPT_COOLDOWN_END, 0L);
                    WormInstinct.clearCooldowns(player);
                    int forgotten = Catalysts.forgetMissing(player);
                    ctx.getSource().sendSuccess(() -> Component.literal("Recargas da minhoca de "
                            + player.getScoreboardName() + " zeradas (" + forgotten + " catalisadores esquecidos)."), true);
                    return 1;
                })));
    }

    private static void openWheel(ServerPlayer player) {
        if (!KEY.isFresh(player) || !CosmicWorm.isWorm(player)) {
            return;
        }
        long left = Math.max(0L, player.getData(MinhocaRegistry.ADAPT_COOLDOWN_END) - player.level().getGameTime());
        int stage = WormStage.of(player);
        byte[] refusals = new byte[WormForm.values().length];
        int[] cooldowns = new int[refusals.length];
        for (WormForm form : WormForm.values()) {
            refusals[form.ordinal()] = (byte) refusal(player, form, stage).ordinal();
            cooldowns[form.ordinal()] = cooldown(player, form, stage) / SECOND;
        }
        PacketDistributor.sendToPlayer(player, new WormWheelPayload((byte) CosmicWorm.form(player).ordinal(), (int) left,
                refusals, cooldowns, (byte) DesertTouch.state(player)));
    }

    // Por que uma forma não pode ser escolhida agora (fora a recarga). A tela mostra o motivo
    public enum Refusal {
        NONE, CURRENT, UNDERGROUND, NETHER, PLAYER_COMBAT, LEVEL;

        public Component text(WormForm form) {
            return Component.translatable("message.megusmp_origins.worm.refusal." + name().toLowerCase(java.util.Locale.ROOT),
                    WormStage.level(minStage(form)));
        }

        public static Refusal byIndex(int index) {
            Refusal[] values = values();
            return index >= 0 && index < values.length ? values[index] : NONE;
        }
    }

    private static Refusal refusal(ServerPlayer player, WormForm form, int stage) {
        if (CosmicWorm.form(player) == form) {
            return Refusal.CURRENT;
        }
        if (stage < minStage(form)) {
            return Refusal.LEVEL;
        }
        if (CosmicWorm.isBurrowed(player)) {
            return Refusal.UNDERGROUND;
        }
        if (form == WormForm.AQUATIC && InfernalForm.isHot(player.level())) {
            return Refusal.NETHER;
        }
        if (form == WormForm.DESERT && InCombat.isInCombatWithPlayer(player)) {
            return Refusal.PLAYER_COMBAT;
        }
        return Refusal.NONE;
    }

    // A escolha da roda (WormChoicePayload)
    public static void choose(ServerPlayer player, int index) {
        if (!CosmicWorm.isWorm(player) || !player.isAlive() || index < 0 || index >= WormForm.values().length) {
            return;
        }
        WormForm form = WormForm.byIndex(index);
        int stage = WormStage.of(player);
        Refusal refusal = refusal(player, form, stage);
        if (refusal == Refusal.CURRENT) {
            return;
        }
        if (refusal != Refusal.NONE) {
            player.displayClientMessage(refusal.text(form).copy().withStyle(ChatFormatting.RED), true);
            return;
        }
        long now = player.level().getGameTime();
        long end = player.getData(MinhocaRegistry.ADAPT_COOLDOWN_END);
        if (end > now) {
            long seconds = (end - now + SECOND - 1) / SECOND;
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.adapt_cooldown",
                    String.format("%d:%02d", seconds / 60, seconds % 60)).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        player.setData(MinhocaRegistry.ADAPT_COOLDOWN_END, now + cooldown(player, form, stage));
        CosmicWorm.setForm(player, form);
        if (form == WormForm.SPATIAL) {
            SpatialForm.onChosen(player, stage);
        }
        effects(player, form);
        player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.adapted", form.displayName())
                .withColor(form.color), true);
    }

    private static void effects(ServerPlayer player, WormForm form) {
        ServerLevel level = player.serverLevel();
        SoundEvent sound = switch (form) {
            case COSMIC -> SoundEvents.AMETHYST_BLOCK_RESONATE;
            case AQUATIC -> SoundEvents.PLAYER_SPLASH_HIGH_SPEED;
            case DESERT -> SoundEvents.SAND_BREAK;
            case INFERNAL -> SoundEvents.BLAZE_SHOOT;
            // Os dois sons da ficha: dentro de uma tempestade e fora dela
            case SPATIAL -> level.isThundering() ? MinhocaRegistry.STORM_BEGIN.get() : MinhocaRegistry.STORM_END.get();
        };
        level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
        // Uma espiral na cor da forma, dos pés à cabeça
        DustParticleOptions dust = new DustParticleOptions(Vec3.fromRGB24(form.color).toVector3f(), 1.3f);
        ParticleBatch batch = new ParticleBatch(level);
        int points = 48;
        for (int i = 0; i < points; i++) {
            double angle = i * 0.55;
            double y = player.getY() + player.getBbHeight() * i / points;
            batch.add(dust, player.getX() + Math.cos(angle) * 0.8, y, player.getZ() + Math.sin(angle) * 0.8,
                    1, 0.05, 0.05, 0.05, 0.0);
        }
        // Só nos pés: na altura dos olhos a fumaça tapava a visão de quem trocou
        batch.add(ParticleTypes.POOF, player.getX(), player.getY() + 0.1, player.getZ(), 12, 0.45, 0.1, 0.45, 0.02);
        batch.send();
    }

    // O relógio da recarga que todas as formas dividem
    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.WORM_ADAPT, CosmicWorm.isWorm(player), 0L, 0, 0L, 0,
                player.getData(MinhocaRegistry.ADAPT_COOLDOWN_END), 0);
    }
}
