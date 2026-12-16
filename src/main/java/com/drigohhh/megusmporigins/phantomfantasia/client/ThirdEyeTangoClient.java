package com.drigohhh.megusmporigins.phantomfantasia.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.phantomfantasia.Insanity;
import com.drigohhh.megusmporigins.phantomfantasia.InsanityView;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.tecelao.client.CloneDummyPlayer;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Third Eye Tango, lado de quem está sendo encarado (o estado vem do servidor, InsanityView):
// - a barra da Insanidade, logo abaixo da mira (no lugar das barras de canalização), mais escura a cada estágio;
// - as alucinações: o Phantom que causou a insanidade (o modelo dele, desenhado com o perfil dele, então o
//   CustomPlayerModels pode aplicar o modelo que ele estiver usando) atravessando a tela. A partir de 25%, de cima para
//   baixo, de frente, a cada 10s (a cada 4s em 100%); a partir de 75%, vários da esquerda para a direita, de lado, um
//   atrás do outro, sem parar (mais juntos em 100%). São só desenhos na tela: não existem no mundo;
// - a partir de 50%, sons que não estão ali (passos, portas, mobs, a caverna); a partir de 75%, risadas (uma a cada
//   10s); em 100%, mais sons.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class ThirdEyeTangoClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "insanity_bar");
    private static final ResourceLocation HALLUCINATION_LAYER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "insanity_hallucinations");

    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    // 25%, 50%, 75% e 100%
    private static final int[] BAR_COLORS = {0xFFB58CD9, 0xFF9B59D0, 0xFF7A2DB8, 0xFF5A0F8F};

    private static final int VERTICAL_INTERVAL = 10 * 20;
    private static final int VERTICAL_INTERVAL_MAX = 4 * 20;
    private static final int VERTICAL_DURATION = 30;
    private static final int HORIZONTAL_INTERVAL = 30;
    private static final int HORIZONTAL_INTERVAL_MAX = 15;
    private static final int HORIZONTAL_DURATION = 40;
    // Tamanho do Phantom na tela, em relação à altura dela
    private static final float VERTICAL_SIZE = 0.6f;
    private static final float HORIZONTAL_SIZE = 0.35f;
    private static final float PLAYER_HEIGHT = 1.8f;
    // Depois de cada risada, a próxima só vem 10s depois
    private static final int LAUGH_COOLDOWN = 10 * 20;

    private static final List<SoundEvent> PHANTOM_SOUNDS = List.of(
            SoundEvents.STONE_STEP, SoundEvents.WOODEN_DOOR_OPEN, SoundEvents.ZOMBIE_AMBIENT, SoundEvents.SKELETON_AMBIENT,
            SoundEvents.SPIDER_AMBIENT, SoundEvents.CREEPER_PRIMED, SoundEvents.ENDERMAN_AMBIENT,
            SoundEvents.WARDEN_HEARTBEAT, SoundEvents.ARROW_SHOOT, SoundEvents.AMBIENT_CAVE.value());

    private record Apparition(boolean vertical, int start, float lane) {
        int duration() {
            return vertical ? VERTICAL_DURATION : HORIZONTAL_DURATION;
        }
    }

    private static final List<Apparition> APPARITIONS = new ArrayList<>();
    private static int ticks;
    private static int nextVertical;
    private static int nextHorizontal;
    private static int nextSound;
    private static int nextLaugh;

    @Nullable private static CloneDummyPlayer dummy;
    @Nullable private static UUID dummyOwner;
    @Nullable private static ClientLevel dummyLevel;

    private ThirdEyeTangoClient() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, HALLUCINATION_LAYER, ThirdEyeTangoClient::renderHallucinations);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, BAR_LAYER, ThirdEyeTangoClient::renderBar);
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (minecraft.getConnection() == null || me == null) {
            InsanityView.reset();
            APPARITIONS.clear();
            dummy = null;
            dummyLevel = null;
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        ticks++;
        APPARITIONS.removeIf(apparition -> ticks - apparition.start() > apparition.duration());
        if (dummy != null) {
            // As pernas andando
            dummy.walkAnimation.update(0.8f, 0.4f);
            dummy.tickCount++;
        }

        int stage = InsanityView.stage();
        RandomSource random = me.getRandom();
        nextVertical = schedule(stage >= 1, nextVertical, stage >= 4 ? VERTICAL_INTERVAL_MAX : VERTICAL_INTERVAL,
                () -> APPARITIONS.add(new Apparition(true, ticks, 0.25f + random.nextFloat() * 0.5f)));
        nextHorizontal = schedule(stage >= 3, nextHorizontal, stage >= 4 ? HORIZONTAL_INTERVAL_MAX : HORIZONTAL_INTERVAL,
                () -> APPARITIONS.add(new Apparition(false, ticks, 0.3f + random.nextFloat() * 0.55f)));

        if (stage >= 2) {
            if (nextSound == 0) {
                nextSound = ticks + 40 + random.nextInt(60);
            } else if (ticks >= nextSound) {
                playPhantomSound(minecraft, me, PHANTOM_SOUNDS.get(random.nextInt(PHANTOM_SOUNDS.size())), random,
                        0.8f + random.nextFloat() * 0.4f, 0.8f + random.nextFloat() * 0.4f);
                nextSound = ticks + (stage >= 4 ? 40 + random.nextInt(60) : 120 + random.nextInt(140));
            }
        } else {
            nextSound = 0;
        }
        // As risadas, a partir de 75%. A recarga não zera quando o estágio cai: a barra pode ficar oscilando no limite de um
        // estágio (qualquer tick sem a encarada a faz descer um pouco), e zerar aqui fazia a espera recomeçar sem parar.
        // Então a risada vem logo ao chegar nos 75%, e depois só a cada LAUGH_COOLDOWN.
        if (stage >= 3 && ticks >= nextLaugh) {
            // Como as vozes do Pinóquio: um dos arquivos do som, sorteado pelo próprio Minecraft, no tom original
            playLaugh(minecraft, me, random);
            nextLaugh = ticks + LAUGH_COOLDOWN;
        }
    }

    // A risada sai perto da cabeça dele (a 1-2 blocos), na categoria dos jogadores: alta e clara, e não some se o volume
    // de ambiente estiver baixo
    private static void playLaugh(Minecraft minecraft, LocalPlayer me, RandomSource random) {
        double angle = random.nextDouble() * Math.PI * 2;
        double distance = 1 + random.nextDouble();
        minecraft.getSoundManager().play(new SimpleSoundInstance(PhantomFantasiaRegistry.INSANITY_LAUGH.get(),
                SoundSource.PLAYERS, 1.0f, 1.0f, random, me.getX() + Math.cos(angle) * distance, me.getEyeY(),
                me.getZ() + Math.sin(angle) * distance));
    }

    // A primeira aparição vem logo ao chegar no estágio; depois, uma a cada interval
    private static int schedule(boolean active, int next, int interval, Runnable spawn) {
        if (!active) {
            return 0;
        }
        if (next == 0) {
            next = ticks + 10;
        }
        if (ticks >= next) {
            spawn.run();
            return ticks + interval;
        }
        return Math.min(next, ticks + interval);
    }

    // Só ele ouve: tocado no cliente, num ponto qualquer em volta dele
    private static void playPhantomSound(Minecraft minecraft, LocalPlayer me, SoundEvent sound, RandomSource random,
                                         float volume, float pitch) {
        double angle = random.nextDouble() * Math.PI * 2;
        double distance = 3 + random.nextDouble() * 6;
        minecraft.getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.AMBIENT, volume, pitch, random,
                me.getX() + Math.cos(angle) * distance, me.getEyeY() + random.nextDouble() * 2 - 1,
                me.getZ() + Math.sin(angle) * distance));
    }

    // ===== Barra =====

    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        float value = InsanityView.value();
        if (value <= 0 || minecraft.options.hideGui) {
            return;
        }
        float bar = Insanity.bar(value);
        int stage = Insanity.stage(value);
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12;
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xAA000000);
        graphics.fill(x, y, x + Math.round(BAR_WIDTH * bar), y + BAR_HEIGHT, BAR_COLORS[Math.max(0, Math.min(stage, 4) - 1)]);
        // Marcas dos 25%, 50% e 75%
        for (int i = 1; i < 4; i++) {
            int mark = x + BAR_WIDTH * i / 4;
            graphics.fill(mark, y, mark + 1, y + BAR_HEIGHT, 0x66000000);
        }
    }

    // ===== Alucinações =====

    private static void renderHallucinations(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (APPARITIONS.isEmpty() || minecraft.player == null || minecraft.level == null) {
            return;
        }
        CloneDummyPlayer phantom = phantom(minecraft);
        if (phantom == null) {
            return;
        }
        // Longe da câmera: assim o nome dele não aparece em cima do desenho
        phantom.setPos(minecraft.player.getX(), minecraft.player.getY() + 500, minecraft.player.getZ());
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        for (Apparition apparition : APPARITIONS) {
            float progress = Mth.clamp((ticks - apparition.start() + partial) / apparition.duration(), 0, 1);
            float size = height * (apparition.vertical() ? VERTICAL_SIZE : HORIZONTAL_SIZE);
            float x;
            float y;
            float bodyRot;
            if (apparition.vertical()) {
                // De cima para baixo, de frente para quem vê
                x = width * apparition.lane();
                y = Mth.lerp(progress, -size, height + size);
                bodyRot = 180;
            } else {
                // Da esquerda para a direita, de lado, olhando para onde vai
                x = Mth.lerp(progress, -size, width + size);
                y = height * apparition.lane();
                bodyRot = 90;
            }
            phantom.yBodyRot = phantom.yBodyRotO = bodyRot;
            phantom.setYRot(bodyRot);
            phantom.yRotO = bodyRot;
            phantom.yHeadRot = phantom.yHeadRotO = bodyRot;
            phantom.setXRot(0);
            phantom.xRotO = 0;
            float scale = size / PLAYER_HEIGHT;
            InventoryScreen.renderEntityInInventory(graphics, x, y, scale,
                    new Vector3f(0, phantom.getBbHeight() / 2 + 0.0625f, 0),
                    new Quaternionf().rotateZ((float) Math.PI), null, phantom);
        }
    }

    // O "Phantom" das alucinações: um jogador de mentira com o perfil de quem causou a insanidade (a skin dele, e o
    // modelo do CustomPlayerModels, se ele usar um). Sem saber quem foi, um perfil qualquer (a skin padrão).
    @Nullable
    private static CloneDummyPlayer phantom(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        UUID owner = InsanityView.starer();
        if (level == null) {
            return null;
        }
        if (dummy == null || dummyLevel != level || (owner != null && !owner.equals(dummyOwner))) {
            ClientPacketListener connection = minecraft.getConnection();
            PlayerInfo info = connection == null || owner == null ? null : connection.getPlayerInfo(owner);
            GameProfile profile = info != null ? info.getProfile()
                    : new GameProfile(owner != null ? owner : UUID.randomUUID(), "Phantom");
            dummy = new CloneDummyPlayer(level, profile, null);
            dummyLevel = level;
            dummyOwner = owner;
        }
        return dummy;
    }
}
