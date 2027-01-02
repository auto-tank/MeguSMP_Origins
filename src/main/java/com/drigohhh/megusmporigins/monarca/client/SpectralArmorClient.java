package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.corrompido.client.CpmModels;
import com.drigohhh.megusmporigins.monarca.SpectralMist;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import javax.annotation.Nullable;

// O visual de quem está na forma do Spectral Mist, em volta da SpectralArmorLayer:
// - a armadura espectral veste o corpo inteiro: a skin, a capa e a armadura de verdade não são desenhadas por baixo (só o
//   desenho: a proteção dela continua valendo). Um modelo do CPM dá lugar ao corpo normal (CpmModels.useVanillaModel);
// - a mão vazia em primeira pessoa usa o braço da armadura;
// - fagulhas de fogo das almas saindo dele (só no cliente, sem pacotes).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SpectralArmorClient {
    private static final double PARTICLE_RANGE_SQR = 48.0 * 48.0;

    // A armadura tirada do jogador que está sendo desenhado agora: volta no Post do mesmo desenho
    @Nullable
    private static NonNullList<ItemStack> undressed;
    private static final ItemStack[] HIDDEN = new ItemStack[4];

    private SpectralArmorClient() {}

    static int absorbed(Player player) {
        return SpectralMist.absorbed(player);
    }

    static boolean showsArmor(Player player) {
        return SpectralMist.isInForm(player) && !player.isInvisible() && !player.isSpectator();
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new SpectralArmorLayer(playerRenderer));
                playerRenderer.addLayer(new MimicryBackLayer(playerRenderer, event.getContext().getItemRenderer()));
            }
        }
    }

    // ===== Esconder o que está por baixo =====

    // LOWEST: depois dos mods que trocam a armadura ou o modelo só para o desenho (Cosmetic Armor, CPM). O vanilla já
    // escolheu as peças visíveis deste quadro e refaz a escolha no próximo jogador
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPre(RenderPlayerEvent.Pre event) {
        dress();
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || !showsArmor(player)) {
            return;
        }
        if (CpmModels.usesModel(player)) {
            CpmModels.useVanillaModel(event.getMultiBufferSource(), event.getRenderer().getModel());
        }
        event.getRenderer().getModel().setAllVisible(false);
        NonNullList<ItemStack> armor = player.getInventory().armor;
        for (int i = 0; i < HIDDEN.length; i++) {
            HIDDEN[i] = armor.get(i);
            // Planando, as asas continuam à vista
            if (i != EquipmentSlot.CHEST.getIndex() || !player.isFallFlying()) {
                armor.set(i, ItemStack.EMPTY);
            }
        }
        undressed = armor;
    }

    // HIGHEST: desfaz na ordem contrária, antes de os outros mods desfazerem o deles
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPost(RenderPlayerEvent.Post event) {
        dress();
    }

    // A garantia: se um desenho falhou no meio, a armadura volta antes de qualquer outra coisa usá-la
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientTickStart(ClientTickEvent.Pre event) {
        dress();
    }

    private static void dress() {
        if (undressed != null) {
            for (int i = 0; i < HIDDEN.length; i++) {
                undressed.set(i, HIDDEN[i]);
                HIDDEN[i] = ItemStack.EMPTY;
            }
            undressed = null;
        }
    }

    // ===== A mão vazia em primeira pessoa =====

    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        if (!showsArmor(event.getPlayer())) {
            return;
        }
        event.setCanceled(true);
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        SpectralArmorLayer.renderHand(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(),
                event.getPlayer(), event.getArm() == HumanoidArm.RIGHT, event.getPlayer().tickCount + partialTick);
    }

    // ===== As fagulhas =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            // Em primeira pessoa, as dele mesmo só atrapalhariam a vista
            if (!showsArmor(player) || player.distanceToSqr(minecraft.player) > PARTICLE_RANGE_SQR
                    || player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
                continue;
            }
            RandomSource random = player.getRandom();
            if (random.nextInt(3) == 0) {
                level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, player.getRandomX(0.9), player.getY()
                        + random.nextDouble() * player.getBbHeight(), player.getRandomZ(0.9), 0.0, 0.03 + 0.03 * random.nextDouble(), 0.0);
            }
        }
    }
}
