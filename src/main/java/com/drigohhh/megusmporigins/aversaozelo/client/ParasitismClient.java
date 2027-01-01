package com.drigohhh.megusmporigins.aversaozelo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.aversaozelo.Parasitism;
import com.drigohhh.megusmporigins.network.ParasiteTrackerPayload;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.tecelao.client.CloneDummyPlayer;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O Parasitismo (Aversão e Zelo Evoluído), lado do cliente:
// - o pedaço da Apatia voando é desenhado como a corrente vanilla (ThrownItemRenderer);
// - o hospedeiro vê no canto de cima da tela a lista dos infectados diretos (nome, fase, distância e uma seta para onde
//   ele está; ParasiteTrackerPayload) e quantas variantes há;
// - o infectado, da Fase 2 em diante (e na variante), a cada 30s tem 1/2 de chance de uma alucinação: correntes ou um
//   vulto escuro (um jogador qualquer, em silhueta) atravessando a tela, ou um som que não está ali;
// - na Fase 3, ele não reconhece ninguém: os nomes acima das cabeças somem e cada outro jogador aparece com a skin de
//   outro (embaralhadas; como o disfarce do Poltergeist, uma cópia com o perfil do outro, então o modelo do CPM vem
//   junto). Só na tela dele.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class ParasitismClient {
    private static final ResourceLocation TRACKER_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "parasite_tracker");
    private static final ResourceLocation HALLUCINATION_LAYER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "parasite_hallucinations");
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final int[] PHASE_COLORS = {0xFF9A9A9A, 0xFF7FD67F, 0xFF3FBF3F, 0xFFE04040};
    private static final int HALLUCINATION_INTERVAL = 30 * 20;
    private static final int APPARITION_TICKS = 30;
    private static final List<SoundEvent> FAKE_SOUNDS = List.of(SoundEvents.CHAIN_STEP, SoundEvents.CHAIN_HIT,
            SoundEvents.WOODEN_DOOR_OPEN, SoundEvents.STONE_STEP, SoundEvents.PANDA_SNEEZE, SoundEvents.ZOMBIE_AMBIENT,
            SoundEvents.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value(), SoundEvents.SILVERFISH_AMBIENT);

    private record Apparition(boolean chain, float lane, boolean leftToRight, long start) {}

    private static List<ParasiteTrackerPayload.Entry> tracked = List.of();
    private static int trackedVariants;
    private static final List<Apparition> APPARITIONS = new ArrayList<>();
    private static long ticks;
    private static long nextHallucination;
    @Nullable
    private static CloneDummyPlayer shade;
    // Fase 3: com que perfil cada outro jogador aparece, e as cópias desenhadas no lugar deles
    private static final Map<UUID, GameProfile> SHUFFLE = new HashMap<>();
    private static final Map<UUID, CloneDummyPlayer> DISGUISES = new HashMap<>();
    private static boolean redrawing;

    private ParasitismClient() {}

    public static void setTracked(List<ParasiteTrackerPayload.Entry> entries, int variants) {
        tracked = entries;
        trackedVariants = variants;
    }

    private static int state(@Nullable Player player) {
        return player == null || !player.getAttributes().hasAttribute(AversaoZeloRegistry.PARASITE_STATE) ? 0
                : (int) player.getAttributeValue(AversaoZeloRegistry.PARASITE_STATE);
    }

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(AversaoZeloRegistry.PARASITE_SHARD.get(), context -> new ThrownItemRenderer<>(context, 1.2f, false));
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, HALLUCINATION_LAYER, ParasitismClient::renderHallucinations);
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, TRACKER_LAYER, ParasitismClient::renderTracker);
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.level == null) {
            tracked = List.of();
            trackedVariants = 0;
            APPARITIONS.clear();
            SHUFFLE.clear();
            DISGUISES.clear();
            shade = null;
            return;
        }
        ticks++;
        int state = state(me);
        APPARITIONS.removeIf(a -> ticks - a.start() > APPARITION_TICKS);
        if (state >= 2 && !minecraft.isPaused()) {
            if (nextHallucination == 0) {
                nextHallucination = ticks + HALLUCINATION_INTERVAL;
            } else if (ticks >= nextHallucination) {
                nextHallucination = ticks + HALLUCINATION_INTERVAL;
                if (me.getRandom().nextBoolean()) {
                    hallucinate(minecraft, me);
                }
            }
        } else {
            nextHallucination = 0;
        }
        if (state == 3) {
            updateShuffle(minecraft.level, me);
        } else if (!SHUFFLE.isEmpty()) {
            SHUFFLE.clear();
            DISGUISES.clear();
        }
    }

    private static void hallucinate(Minecraft minecraft, LocalPlayer me) {
        RandomSource random = me.getRandom();
        if (random.nextBoolean()) {
            // Um som que não está ali, por perto
            SoundEvent sound = FAKE_SOUNDS.get(random.nextInt(FAKE_SOUNDS.size()));
            double angle = random.nextDouble() * Mth.TWO_PI;
            double distance = 3 + random.nextDouble() * 6;
            minecraft.level.playLocalSound(me.getX() + Math.cos(angle) * distance, me.getY(), me.getZ() + Math.sin(angle) * distance,
                    sound, SoundSource.AMBIENT, 0.8f, 0.7f + random.nextFloat() * 0.5f, false);
        } else {
            // Correntes ou um vulto atravessando a tela
            int count = 1 + random.nextInt(3);
            boolean chain = random.nextBoolean();
            for (int i = 0; i < count; i++) {
                APPARITIONS.add(new Apparition(chain, 0.2f + random.nextFloat() * 0.6f, random.nextBoolean(), ticks + i * 4L));
            }
        }
    }

    // ===== As alucinações =====

    private static void renderHallucinations(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (APPARITIONS.isEmpty() || minecraft.player == null || minecraft.level == null) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        for (Apparition apparition : APPARITIONS) {
            float progress = (ticks - apparition.start() + partial) / APPARITION_TICKS;
            if (progress < 0 || progress > 1) {
                continue;
            }
            float t = apparition.leftToRight() ? progress : 1.0f - progress;
            if (apparition.chain()) {
                float size = height * 0.35f;
                float x = Mth.lerp(t, -size, width + size);
                float y = height * apparition.lane();
                graphics.pose().pushPose();
                graphics.pose().translate(x, y, 0);
                graphics.pose().scale(size / 16.0f, size / 16.0f, 1.0f);
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 0.6f);
                graphics.renderItem(new ItemStack(Items.CHAIN), -8, -8);
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                graphics.pose().popPose();
            } else {
                CloneDummyPlayer figure = shade(minecraft);
                if (figure == null) {
                    continue;
                }
                figure.setPos(minecraft.player.getX(), minecraft.player.getY() + 500, minecraft.player.getZ());
                float size = height * 0.55f;
                float x = Mth.lerp(t, -size, width + size);
                float bodyRot = apparition.leftToRight() ? 90 : -90;
                figure.yBodyRot = figure.yBodyRotO = bodyRot;
                figure.setYRot(bodyRot);
                figure.yRotO = bodyRot;
                figure.yHeadRot = figure.yHeadRotO = bodyRot;
                // Um vulto: o desenho escurecido
                RenderSystem.setShaderColor(0.05f, 0.05f, 0.06f, 0.85f);
                InventoryScreen.renderEntityInInventory(graphics, x, height * apparition.lane() + size / 2, size / 1.8f,
                        new Vector3f(0, figure.getBbHeight() / 2 + 0.0625f, 0), new Quaternionf().rotateZ((float) Math.PI),
                        null, figure);
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            }
        }
    }

    // O vulto: um jogador de mentira com o perfil de alguém online (ou a skin padrão)
    @Nullable
    private static CloneDummyPlayer shade(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level == null) {
            return null;
        }
        if (shade == null || shade.level() != level) {
            ClientPacketListener connection = minecraft.getConnection();
            List<PlayerInfo> infos = connection == null ? List.of() : new ArrayList<>(connection.getOnlinePlayers());
            GameProfile profile = infos.isEmpty() ? new GameProfile(UUID.randomUUID(), "?")
                    : infos.get(level.random.nextInt(infos.size())).getProfile();
            shade = new CloneDummyPlayer(level, profile, null);
        }
        return shade;
    }

    // ===== Fase 3: ninguém é quem parece =====

    // Cada outro jogador recebe o perfil de outro (embaralhado sem repetir o dele, quando dá), refeito quando alguém
    // entra ou sai
    private static void updateShuffle(ClientLevel level, LocalPlayer me) {
        List<AbstractClientPlayer> others = new ArrayList<>();
        for (AbstractClientPlayer player : level.players()) {
            if (player != me) {
                others.add(player);
            }
        }
        boolean changed = others.size() != SHUFFLE.size();
        for (AbstractClientPlayer player : others) {
            if (!SHUFFLE.containsKey(player.getUUID())) {
                changed = true;
            }
        }
        if (changed) {
            SHUFFLE.clear();
            DISGUISES.clear();
            List<GameProfile> profiles = new ArrayList<>();
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection != null) {
                for (PlayerInfo info : connection.getOnlinePlayers()) {
                    profiles.add(info.getProfile());
                }
            }
            Collections.shuffle(profiles);
            for (int i = 0; i < others.size() && !profiles.isEmpty(); i++) {
                UUID id = others.get(i).getUUID();
                GameProfile pick = profiles.get(i % profiles.size());
                if (pick.getId().equals(id) && profiles.size() > 1) {
                    pick = profiles.get((i + 1) % profiles.size());
                }
                SHUFFLE.put(id, pick);
            }
        }
        // As cópias seguem os jogadores de verdade (posição, pose, golpes, armadura e o que está nas mãos)
        for (AbstractClientPlayer player : others) {
            GameProfile profile = SHUFFLE.get(player.getUUID());
            if (profile == null) {
                continue;
            }
            CloneDummyPlayer copy = DISGUISES.computeIfAbsent(player.getUUID(), id -> new CloneDummyPlayer(level, profile, null));
            copy.copyFromPlayer(player);
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack item = player.getItemBySlot(slot);
                if (!ItemStack.matches(copy.getItemBySlot(slot), item)) {
                    copy.setItemSlot(slot, item.copy());
                }
            }
            copy.calculateEntityAnimation(false);
        }
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (redrawing || DISGUISES.isEmpty() || event.getEntity() instanceof CloneDummyPlayer) {
            return;
        }
        Player player = event.getEntity();
        CloneDummyPlayer copy = DISGUISES.get(player.getUUID());
        if (copy == null || player.level().getPlayerByUUID(player.getUUID()) != player) {
            return;
        }
        event.setCanceled(true);
        float partialTick = event.getPartialTick();
        redrawing = true;
        try {
            Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(copy).render(copy,
                    player.getViewYRot(partialTick), partialTick, event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight());
        } finally {
            redrawing = false;
        }
    }

    // Os nomes acima das cabeças dos outros jogadores somem
    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getEntity() instanceof Player player && player != minecraft.player && state(minecraft.player) == 3) {
            event.setCanRender(TriState.FALSE);
        }
    }

    // ===== A lista do hospedeiro =====

    private static void renderTracker(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || (tracked.isEmpty() && trackedVariants == 0)
                || !Parasitism.isEvolved(me)) {
            return;
        }
        int x = 4;
        int y = 4;
        for (ParasiteTrackerPayload.Entry entry : tracked) {
            String phase = entry.phase() == 0 ? "incubando" : "fase " + entry.phase();
            String where;
            if (entry.distance() < 0) {
                where = "outra dimensão";
            } else {
                float relative = Mth.wrapDegrees(entry.yaw() - me.getYRot());
                int index = Math.floorMod(Math.round(relative / 45.0f), ARROWS.length);
                where = entry.distance() + "m " + ARROWS[index];
            }
            int color = PHASE_COLORS[Mth.clamp(entry.phase(), 0, 3)];
            graphics.drawString(minecraft.font, entry.name() + " · " + phase + " · " + where, x, y, color, true);
            y += 10;
        }
        if (trackedVariants > 0) {
            graphics.drawString(minecraft.font, "+" + trackedVariants + (trackedVariants == 1 ? " variante" : " variantes"),
                    x, y, PHASE_COLORS[0], true);
        }
    }
}
