package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.UUID;

// Minhoca Cósmica: o centro da origem. Um tick só por jogador (os outros arquivos não têm o deles): confere a forma e o
// estágio (WormStage), passa o tick para a forma atual e, quando ela muda (ou ele deixa de ser a minhoca, morre, sai ou
// vira espectador), desfaz o que a anterior tinha ligado.
// As formas: CosmicForm, AquaticForm, DesertForm, InfernalForm e SpatialForm. Trocar de forma: Adapt. A segunda tecla:
// WormInstinct. A cauda: client/WormTailLayer.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CosmicWorm {
    private static final ResourceLocation FORM_ID = MeguSMPOrigins.id("worm_form");
    private static final ResourceLocation TAIL_ID = MeguSMPOrigins.id("worm_tail");
    private static final ResourceLocation TAIL_HEALTH_ID = MeguSMPOrigins.id("worm_tail_health");
    private static final ResourceLocation POWER_ID = MeguSMPOrigins.id("worm_power");
    private static final ResourceLocation NAMELESS_ID = MeguSMPOrigins.id("worm_nameless");
    // Meio coração por segmento novo
    private static final double HEALTH_PER_SEGMENT = 1.0;

    private static final class Running {
        WormForm form;
        int stage;
    }

    // Só no servidor: a forma que está ligada em cada minhoca
    private static final Map<UUID, Running> RUNNING = PlayerMemory.untilLogout();

    private CosmicWorm() {}

    // ===== Consultas (valem nos dois lados: os atributos são sincronizados) =====

    public static boolean isWorm(Player player) {
        return player.getAttributeValue(MinhocaRegistry.COSMIC_WORM) > 0 && !player.isSpectator();
    }

    // No servidor, a forma salva; no cliente, a do atributo
    public static WormForm form(Player player) {
        return WormForm.byIndex(player instanceof ServerPlayer server ? server.getData(MinhocaRegistry.FORM)
                : (int) player.getAttributeValue(MinhocaRegistry.WORM_FORM));
    }

    public static boolean isForm(Player player, WormForm form) {
        return isWorm(player) && form(player) == form;
    }

    // De 0 a 1 (ver MinhocaRegistry.WORM_POWER)
    public static double power(Player player) {
        return player.getAttributeValue(MinhocaRegistry.WORM_POWER);
    }

    public static boolean isBurrowed(Player player) {
        return player.getAttributeValue(MinhocaRegistry.WORM_BURROWED) > 0;
    }

    public static boolean isNameless(Player player) {
        return player.getAttributeValue(MinhocaRegistry.WORM_NAMELESS) > 0;
    }

    // ===== Servidor =====

    static void setForm(ServerPlayer player, WormForm form) {
        player.setData(MinhocaRegistry.FORM, form.ordinal());
    }

    static void setPower(ServerPlayer player, double power) {
        flag(player, MinhocaRegistry.WORM_POWER, POWER_ID, power);
    }

    static void setNameless(ServerPlayer player, boolean nameless) {
        flag(player, MinhocaRegistry.WORM_NAMELESS, NAMELESS_ID, nameless ? 1 : 0);
    }

    private static void flag(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double value) {
        Modifiers.setOrRemove(player, attribute, id, value, AttributeModifier.Operation.ADD_VALUE);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Running running = RUNNING.get(player.getUUID());
        if (!isWorm(player)) {
            if (running != null) {
                stop(player);
            }
            return;
        }
        if (!player.isAlive()) {
            return;
        }
        int stage = WormStage.of(player);
        WormForm form = form(player);
        // O nível caiu e a forma dele ficou trancada (a Infernal, abaixo do nível 10)
        if (stage < Adapt.minStage(form)) {
            setForm(player, WormForm.COSMIC);
            form = WormForm.COSMIC;
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.form_lost"), true);
        }
        long now = player.level().getGameTime();
        if (running == null) {
            running = new Running();
            running.stage = stage;
            RUNNING.put(player.getUUID(), running);
            giveFirstCatalyst(player);
        }
        if (running.form != form) {
            if (running.form != null) {
                leave(player, running.form);
            }
            running.form = form;
        }
        if (running.stage != stage) {
            announceStage(player, running.stage, stage);
            running.stage = stage;
        }
        flag(player, MinhocaRegistry.WORM_FORM, FORM_ID, form.ordinal());
        flag(player, MinhocaRegistry.WORM_TAIL, TAIL_ID, stage);
        flag(player, Attributes.MAX_HEALTH, TAIL_HEALTH_ID, stage * HEALTH_PER_SEGMENT);
        AquaticForm.tickAfterglow(player, now);
        switch (form) {
            case COSMIC -> CosmicForm.tick(player, stage, now);
            case AQUATIC -> AquaticForm.tick(player, stage, now);
            case DESERT -> DesertForm.tick(player, stage, now);
            case INFERNAL -> InfernalForm.tick(player, stage, now);
            case SPATIAL -> SpatialForm.tick(player, stage, now);
        }
    }

    private static void leave(ServerPlayer player, WormForm form) {
        switch (form) {
            case COSMIC -> CosmicForm.leave(player);
            case AQUATIC -> AquaticForm.leave(player);
            case DESERT -> DesertForm.leave(player);
            case INFERNAL -> InfernalForm.leave(player);
            case SPATIAL -> SpatialForm.leave(player);
        }
        setPower(player, 0);
        setNameless(player, false);
    }

    private static void stop(ServerPlayer player) {
        Running running = RUNNING.remove(player.getUUID());
        if (running == null) {
            return;
        }
        if (running.form != null) {
            leave(player, running.form);
        }
        flag(player, MinhocaRegistry.WORM_FORM, FORM_ID, 0);
        flag(player, MinhocaRegistry.WORM_TAIL, TAIL_ID, 0);
        flag(player, Attributes.MAX_HEALTH, TAIL_HEALTH_ID, 0);
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    private static void announceStage(ServerPlayer player, int before, int now) {
        boolean grew = now > before;
        player.displayClientMessage(Component.translatable(grew ? "message.megusmp_origins.worm.grew"
                : "message.megusmp_origins.worm.shrank", WormStage.level(now)).withColor(form(player).color), false);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                grew ? SoundEvents.PLAYER_LEVELUP : SoundEvents.SHULKER_CLOSE, SoundSource.PLAYERS, 0.6f, grew ? 0.6f : 0.7f);
    }

    // Toda Minhoca Cósmica nasce com um catalisador espacial, uma vez só
    private static void giveFirstCatalyst(ServerPlayer player) {
        if (player.getData(MinhocaRegistry.GOT_CATALYST)) {
            return;
        }
        player.setData(MinhocaRegistry.GOT_CATALYST, true);
        player.getInventory().placeItemBackInInventory(new ItemStack(MinhocaRegistry.CATALYST_ITEM.get()));
    }

    // LOWEST: depois de quem ainda precisa saber a forma dele (InCombat, as recompensas)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.isCanceled()) {
            stop(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stop(player);
        }
    }
}
