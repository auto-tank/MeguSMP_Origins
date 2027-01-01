package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Barra de Dor do Pinóquio Evoluído (atributo megusmp_origins:pain, de 0 a 100; desenhada em PainBarHud, acima da
// lubrificação). Ele sofre com a dor dos outros e com a própria:
// - presenciar: qualquer ser vivo ferido a até 16 blocos dele enche 1% por coração de dano;
// - em si mesmo: cada golpe de outro (jogador, mob, flecha...) enche 3%; cada dano que ele mesmo se causa ou que vem
//   do ambiente (queda, o superaquecimento do Dar Corda...) enche 6%. O superaquecimento conta uma vez só, não a cada
//   segundo de dano.
// Fogo e lava não contam (ele é imune), nem a aura da Forma Verdadeira (senão ela se sustentaria sozinha), nem o dano
// da Corrupção perto dos Corrompidos (senão o castigo o ajudaria). Só enche com
// o corpo funcionando (não petrificado nem coração). Não esvazia sozinha: só o Dar Corda e a Forma Verdadeira gastam.
// Fica salva com o jogador e passa para o corpo novo.
// Para testes (staff, OP nível 2): /megusmp_origins_dor <jogadores> mostra a barra e /megusmp_origins_dor <jogadores>
// <0 a 100> a define.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class PainBar {
    public static final double MAX = PinoquioRegistry.MAX_PAIN;
    private static final double WITNESS_RADIUS_SQR = 16.0 * 16.0;
    private static final double PER_WITNESSED_HEART = 1.0;
    private static final double PER_HIT_TAKEN = 3.0;
    private static final double PER_SELF_HIT = 6.0;

    // Só no servidor: o superaquecimento (pelo fim dele) que já encheu a barra de cada um
    private static final Map<UUID, Long> COUNTED_OVERHEAT = new HashMap<>();

    private PainBar() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static boolean isEvolved(Player player) {
        return player.getAttributes().hasAttribute(PinoquioRegistry.PINOCCHIO_EVOLVED)
                && player.getAttributeValue(PinoquioRegistry.PINOCCHIO_EVOLVED) > 0.5;
    }

    public static double pain(Player player) {
        return player.getAttributes().hasAttribute(PinoquioRegistry.PAIN)
                ? player.getAttributeBaseValue(PinoquioRegistry.PAIN) : 0.0;
    }

    public static void set(Player player, double value) {
        AttributeInstance instance = player.getAttribute(PinoquioRegistry.PAIN);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(value, 0.0, MAX));
        }
    }

    public static void add(Player player, double amount) {
        set(player, pain(player) + amount);
    }

    // Enche só com o corpo funcionando (inclusive na Forma Verdadeira)
    private static boolean canFill(ServerPlayer player) {
        return isEvolved(player) && player.isAlive() && ClockworkBody.state(player) == ClockworkBody.NORMAL;
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        float dealt = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        DamageSource source = event.getSource();
        if (dealt <= 0.0f || source.is(TrueForm.GUILT) || source.is(DamageTypeTags.IS_FIRE)
                || source.is(CorrompidoRegistry.CORRUPTION_DAMAGE)) {
            return;
        }
        if (victim instanceof ServerPlayer self && canFill(self) && firstOverheatHit(self, source)) {
            Entity attacker = source.getEntity();
            add(self, attacker == null || attacker == self ? PER_SELF_HIT : PER_HIT_TAKEN);
        }
        if (victim instanceof ArmorStand) {
            return;
        }
        for (ServerPlayer witness : level.players()) {
            if (witness != victim && canFill(witness) && witness.distanceToSqr(victim) <= WITNESS_RADIUS_SQR) {
                add(witness, dealt / 2.0 * PER_WITNESSED_HEART);
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_dor")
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
                context.getSource().sendFailure(Component.literal(name + " não é o Pinóquio Evoluído."));
                continue;
            }
            if (value >= 0) {
                set(player, value);
            }
            Component line = Component.literal("Barra de Dor de " + name + ": " + (int) pain(player) + "%");
            context.getSource().sendSuccess(() -> line, value >= 0);
            done++;
        }
        return done;
    }

    // O superaquecimento fere a cada segundo, mas enche a barra uma vez só (no primeiro dano dele)
    private static boolean firstOverheatHit(ServerPlayer player, DamageSource source) {
        if (!source.is(WindUp.OVERHEAT)) {
            return true;
        }
        long end = WindUp.overheatEnd(player);
        Long counted = COUNTED_OVERHEAT.put(player.getUUID(), end);
        return counted == null || counted != end;
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        COUNTED_OVERHEAT.remove(event.getEntity().getUUID());
    }

    // A barra passa para o corpo novo (os atributos não passam sozinhos)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        set(event.getEntity(), pain(event.getOriginal()));
    }
}
