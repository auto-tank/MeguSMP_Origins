package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

// A Barra de Névoa do Monarca Espectral Evoluído (atributo megusmp_origins:mist, de 0 a 100; desenhada em MistBarHud),
// que libera o Spectral Mist (SpectralMist):
// - dano causado por ele ou pelos espectros dele (as bestas e o que elas invocam): 1% por coração;
// - dano que ele recebe: 2% por coração.
// Um golpe conta no máximo a vida inteira de quem o levou. Não contam os aliados, suportes de armadura, os Espinhos e o
// dano da Corrupção. Não enche enquanto ele canaliza, usa a armadura ou está enfraquecido. Não esvazia sozinha: só o
// Spectral Mist a gasta. Fica salva com o jogador e passa para o corpo novo.
// O dano que ele mesmo causa também é o que mantém a armadura (SpectralMist.keepForm).
// Para testes (staff, OP nível 2): /megusmp_origins_nevoa <jogadores> mostra a barra e /megusmp_origins_nevoa
// <jogadores> <0 a 100> a define.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class MistBar {
    public static final double MAX = MonarcaRegistry.MAX_MIST;
    private static final double PER_POINT_DEALT = 0.5;
    private static final double PER_POINT_TAKEN = 1.0;

    private MistBar() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static boolean isEvolved(Player player) {
        return player.getAttributes().hasAttribute(MonarcaRegistry.MONARCA_EVOLVED)
                && player.getAttributeValue(MonarcaRegistry.MONARCA_EVOLVED) > 0.5;
    }

    public static double mist(Player player) {
        return player.getAttributes().hasAttribute(MonarcaRegistry.MIST)
                ? player.getAttributeBaseValue(MonarcaRegistry.MIST) : 0.0;
    }

    public static void set(Player player, double value) {
        AttributeInstance instance = player.getAttribute(MonarcaRegistry.MIST);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(value, 0.0, MAX));
        }
    }

    private static void fill(ServerPlayer player, double amount) {
        if (isEvolved(player) && player.isAlive() && !SpectralMist.isSpent(player)) {
            set(player, mist(player) + amount);
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        // O que a Absorção segurou também conta; o que passou da vida do alvo, não
        double damage = Math.min(victim.getMaxHealth(),
                event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION));
        DamageSource source = event.getSource();
        if (damage <= 0.0) {
            return;
        }
        Entity attacker = source.getEntity();
        ServerPlayer dealer = attacker instanceof ServerPlayer player ? player : Spectres.ownerOf(attacker);
        if (dealer != null && dealer != victim && !(victim instanceof ArmorStand) && !source.is(DamageTypes.THORNS)
                && isEvolved(dealer) && !MediadorAllies.isAlly(dealer, victim)) {
            fill(dealer, damage * PER_POINT_DEALT);
            if (attacker == dealer) {
                SpectralMist.keepForm(dealer);
            }
        }
        if (victim instanceof ServerPlayer self && !source.is(CorrompidoRegistry.CORRUPTION_DAMAGE)) {
            fill(self, damage * PER_POINT_TAKEN);
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_nevoa")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> command(ctx, -1))
                        .then(Commands.argument("valor", IntegerArgumentType.integer(0, (int) MAX))
                                .executes(ctx -> command(ctx, IntegerArgumentType.getInteger(ctx, "valor"))))));
    }

    // value -1: só mostra
    private static int command(CommandContext<CommandSourceStack> context, int value) throws CommandSyntaxException {
        int done = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(context, "jogadores")) {
            String name = player.getGameProfile().getName();
            if (!isEvolved(player)) {
                context.getSource().sendFailure(Component.literal(name + " não é o Monarca Espectral Evoluído."));
                continue;
            }
            if (value >= 0) {
                set(player, value);
            }
            Component line = Component.literal("Barra de Névoa de " + name + ": " + (int) mist(player) + "%");
            context.getSource().sendSuccess(() -> line, value >= 0);
            done++;
        }
        return done;
    }

    // A barra passa para o corpo novo (os atributos não passam sozinhos)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        set(event.getEntity(), mist(event.getOriginal()));
    }
}
