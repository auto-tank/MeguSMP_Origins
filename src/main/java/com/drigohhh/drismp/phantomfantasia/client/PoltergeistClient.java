package com.drigohhh.drismp.phantomfantasia.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.network.SpiritDuelKeyPayload;
import com.drigohhh.drismp.phantomfantasia.Poltergeist;
import com.drigohhh.drismp.phantomfantasia.PoltergeistDisguise;
import com.drigohhh.drismp.phantomfantasia.PoltergeistDisguise.Disguise;
import com.drigohhh.drismp.phantomfantasia.SpiritDuel;
import com.drigohhh.drismp.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.drismp.tecelao.client.CloneDummyPlayer;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.WeakHashMap;

// Poltergeist, lado do cliente:
// - quem está num corpo é desenhado como ele: num mob, como o mob (montado dos dados que o servidor mandou, seguindo a
//   posição, os giros e os passos do jogador, com os itens das mãos dele); no corpo de outro jogador, como a vítima
//   (um CloneDummyPlayer com o perfil dela: a skin, o nome e o modelo do CPM);
// - na disputa espiritual, o Phantom Fantasia some, os dois ficam parados, sem usar nada nem abrir telas, e as letras e o
//   espaço apertados vão para o servidor (SpiritDuelKeyPayload);
// - no corpo de outro jogador, o inventário não abre (a vítima sem corpo vira fantasma pela forma espectral, ver
//   SpectralForm e GhostFlightClient).
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class PoltergeistClient {
    // Os corpos desenhados de cada jogador disfarçado (e o disfarce de onde saíram, para refazer quando ele muda)
    private record Body(Disguise disguise, Entity entity) {}

    private static final Map<Player, Body> BODIES = new WeakHashMap<>();
    // O corpo é desenhado de novo de dentro do próprio evento; sem isso o evento entraria em laço
    private static boolean redrawing;

    private PoltergeistClient() {}

    // ===== O disfarce =====

    // HIGH: antes da forma espectral (que só mexe em quem está fora de um corpo)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (redrawing || !(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        // Na disputa, o espírito some
        if (SpiritDuel.duelRole(player) == PhantomFantasiaRegistry.DUEL_ATTACKER) {
            event.setCanceled(true);
            return;
        }
        Disguise disguise = PoltergeistDisguise.of(player);
        if (disguise == null) {
            return;
        }
        Entity body = bodyFor(player, disguise);
        if (body == null) {
            return;
        }
        event.setCanceled(true);
        float partialTick = event.getPartialTick();
        sync(player, body);
        redrawing = true;
        try {
            Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(body).render(body,
                    player.getViewYRot(partialTick), partialTick, event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight());
        } finally {
            redrawing = false;
        }
    }

    private static Entity bodyFor(AbstractClientPlayer player, Disguise disguise) {
        Body body = BODIES.get(player);
        if (body != null && body.disguise() == disguise && body.entity().level() == player.level()) {
            return body.entity();
        }
        if (!(player.level() instanceof ClientLevel level)) {
            return null;
        }
        Entity entity;
        if (disguise.kind() == PoltergeistDisguise.PLAYER && disguise.skinOwner() != null) {
            // O perfil da vítima: com ele vêm a skin, o nome e o modelo do CPM dela
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection == null ? null : connection.getPlayerInfo(disguise.skinOwner());
            GameProfile profile = info != null ? info.getProfile() : new GameProfile(disguise.skinOwner(), disguise.name());
            entity = new CloneDummyPlayer(level, profile, null);
        } else {
            entity = EntityType.create(disguise.data(), level).orElse(null);
            if (entity == null) {
                return null;
            }
            entity.setSilent(true);
        }
        BODIES.put(player, new Body(disguise, entity));
        return entity;
    }

    // O corpo segue o jogador: posição, giros, pose, golpes, dano e os itens das mãos
    private static void sync(AbstractClientPlayer player, Entity body) {
        if (body instanceof CloneDummyPlayer dummy) {
            dummy.copyFromPlayer(player);
            return;
        }
        body.setPos(player.getX(), player.getY(), player.getZ());
        body.xo = player.xo;
        body.yo = player.yo;
        body.zo = player.zo;
        body.setYRot(player.getYRot());
        body.yRotO = player.yRotO;
        body.setXRot(player.getXRot());
        body.xRotO = player.xRotO;
        body.setOnGround(player.onGround());
        if (body instanceof LivingEntity living) {
            living.yHeadRot = player.yHeadRot;
            living.yHeadRotO = player.yHeadRotO;
            living.yBodyRot = player.yBodyRot;
            living.yBodyRotO = player.yBodyRotO;
            living.swinging = player.swinging;
            living.swingTime = player.swingTime;
            living.swingingArm = player.swingingArm;
            living.attackAnim = player.attackAnim;
            living.oAttackAnim = player.oAttackAnim;
            living.hurtTime = player.hurtTime;
            living.hurtDuration = player.hurtDuration;
            for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                ItemStack held = player.getItemBySlot(slot);
                if (!ItemStack.matches(living.getItemBySlot(slot), held)) {
                    living.setItemSlot(slot, held.copy());
                }
            }
        }
    }

    // Os passos e a idade do corpo andam junto com o jogador (as pernas, as patas, os braços e o "respirar" dos
    // modelos), no corpo de mob e no de outro jogador: a mesma conta que o vanilla faz para o próprio jogador a cada
    // tick, então o balanço sai igual ao dele
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            PoltergeistDisguise.clearClient();
            BODIES.clear();
            return;
        }
        for (Map.Entry<Player, Body> entry : BODIES.entrySet()) {
            Player player = entry.getKey();
            Entity body = entry.getValue().entity();
            body.tickCount++;
            if (body instanceof LivingEntity living) {
                float moved = (float) Math.sqrt(Math.pow(player.getX() - player.xo, 2) + Math.pow(player.getZ() - player.zo, 2));
                living.walkAnimation.update(Math.min(moved * 4.0f, 1.0f), 0.4f);
            }
        }
    }

    // ===== A disputa espiritual =====

    private static boolean inDuel() {
        LocalPlayer me = Minecraft.getInstance().player;
        return me != null && SpiritDuel.duelRole(me) != 0;
    }

    // Parados: sem andar, pular ou agachar
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || SpiritDuel.duelRole(me) == 0) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (inDuel()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    // As letras também são atalhos do jogo: largar e trocar de mão não acontecem na disputa
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        if (!inDuel()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        consume(minecraft.options.keyDrop);
        consume(minecraft.options.keySwapOffhand);
    }

    private static void consume(KeyMapping key) {
        while (key.consumeClick()) {
            // só esvazia os cliques acumulados
        }
    }

    // Nenhuma tela abre na disputa (inventário, chat...), a não ser o menu de pausa; no corpo de outro jogador, o
    // inventário não abre
    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || event.getNewScreen() == null || event.getNewScreen() instanceof PauseScreen) {
            return;
        }
        boolean inventory = event.getNewScreen() instanceof InventoryScreen
                || event.getNewScreen() instanceof CreativeModeInventoryScreen;
        if (SpiritDuel.duelRole(me) != 0
                || (inventory && Poltergeist.body(me) == PhantomFantasiaRegistry.BODY_PLAYER)) {
            event.setCanceled(true);
        }
    }

    // As letras e o espaço apertados na disputa vão para o servidor, que confere se era a tecla da vez
    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS || Minecraft.getInstance().screen != null || !inDuel()) {
            return;
        }
        int key = event.getKey();
        if (key == GLFW.GLFW_KEY_SPACE || (key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z)) {
            SpiritDuelKeyPayload.send(key);
        }
    }
}
