package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.SpectralForm;
import com.drigohhh.megusmporigins.maskeman.Lasso;
import com.drigohhh.megusmporigins.network.DisguisePayload;
import com.drigohhh.megusmporigins.phantomfantasia.PoltergeistDisguise.Disguise;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O Poltergeist num jogador:
// - A disputa espiritual (o QTE), de 12s: o Phantom Fantasia some num estouro de almas, a música do chefe começa a
//   tocar saindo dele (a 40%) e os dois ficam parados, sem levar dano de fora e sem poder ser interrompidos. A cada 3s
//   aparece na tela uma tecla nova (uma letra ou o espaço): cada acerto vale 1 ponto e tecla errada não conta (o cliente
//   manda as teclas por SpiritDuelKeyPayload). No fim, ganha quem tiver mais pontos (no empate, a vítima segura o corpo).
// - Perdendo, o espírito dele se desestabiliza: Lentidão III e Fadiga de Mineração II por 5s e tangível por 5s (sem voar
//   por 10s), a música para e toca o trombone triste.
// - Ganhando, a música continua até ele sair do corpo e ele fica 15s no corpo da vítima: no lugar dela, com a vida dela, desenhado com a skin
//   dela (PoltergeistDisguise) e usando a hotbar de verdade dela (o inventário dele fica guardado, o resto do dela fica
//   com ela, e o inventário não abre). A vítima vira um fantasma: a forma espectral do Fragmentado (intocável, invisível
//   para os mobs, translúcida, sem tocar em nada, nem com o clique direito), flutuando até 10 blocos do chão. No fim, o corpo volta para ela
//   onde ele estiver, com a vida que tiver, e o que sobrou da hotbar volta para ela. Se o corpo morrer, a vítima morre
//   de verdade e ele volta à forma fantasmagórica.
// - Ganhando ou perdendo, a habilidade fica 2 minutos em recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SpiritDuel {
    private static final int DUEL_TICKS = 12 * 20;
    private static final int KEY_TICKS = 3 * 20;
    private static final int HIJACK_TICKS = 15 * 20;
    private static final int LOSS_EFFECT_TICKS = 5 * 20;
    private static final float MUSIC_VOLUME = 0.25f;
    private static final float FAIL_VOLUME = 0.4f;
    private static final double STOP_SOUND_RANGE = 64.0;
    private static final int TITLE_STAY_TICKS = 30;
    // As teclas sorteadas: as letras e o espaço (códigos do GLFW)
    private static final int KEY_SPACE = 32;
    private static final int KEY_A = 65;
    private static final int KEY_Z = 90;
    private static final String STASH_TAG = "megusmp_origins_poltergeist_stash";

    private static final ResourceLocation DUEL_ID = Poltergeist.id("spirit_duel_state");
    private static final ResourceLocation HIJACKED_ID = Poltergeist.id("hijacked_state");
    private static final ResourceLocation HIJACKED_FLIGHT_ID = Poltergeist.id("hijacked_flight");
    private static final ResourceLocation FROZEN_SPEED_ID = Poltergeist.id("spirit_duel_frozen_speed");
    private static final ResourceLocation FROZEN_JUMP_ID = Poltergeist.id("spirit_duel_frozen_jump");

    private static final class Duel {
        final UUID attacker;
        final UUID defender;
        final long startedAt;
        int key;
        long keyChangesAt;
        int attackerScore;
        int defenderScore;

        Duel(UUID attacker, UUID defender, long startedAt) {
            this.attacker = attacker;
            this.defender = defender;
            this.startedAt = startedAt;
        }
    }

    private static final class Hijack {
        final UUID attacker;
        final UUID defender;
        final long endsAt;

        Hijack(UUID attacker, UUID defender, long endsAt) {
            this.attacker = attacker;
            this.defender = defender;
            this.endsAt = endsAt;
        }
    }

    // Só no servidor: cada disputa e cada corpo tomado, pelos dois participantes
    private static final Map<UUID, Duel> DUELS = new HashMap<>();
    private static final Map<UUID, Hijack> HIJACKS = new HashMap<>();

    private SpiritDuel() {}

    // Vale nos dois lados: numa disputa, no corpo de alguém ou sem o próprio corpo
    public static boolean isInvolved(Player player) {
        return duelRole(player) != 0 || isHijacked(player) || Poltergeist.body(player) == PhantomFantasiaRegistry.BODY_PLAYER;
    }

    public static int duelRole(Player player) {
        return (int) player.getAttributeValue(PhantomFantasiaRegistry.DUEL);
    }

    public static boolean isHijacked(Player player) {
        return player.getAttributeValue(PhantomFantasiaRegistry.HIJACKED) > 0;
    }

    @Nullable
    static String refusal(ServerPlayer victim) {
        if (victim.isSpectator() || victim.isCreative()) {
            return "Não dá para possuir esse jogador agora";
        }
        if (bodyUnavailable(victim) || MindlessDungeon.isTargeted(victim)) {
            return "Esse jogador não tem um corpo para você tomar agora";
        }
        return null;
    }

    // Sem um corpo comum agora: fantasma, numa disputa ou num corpo tomado, petrificado ou em forma de coração, laçado,
    // num corpo de mob, ou na psicose do Mindless Dungeon. Vale para as duas habilidades
    static boolean bodyUnavailable(ServerPlayer victim) {
        return SpectralForm.isSpectral(victim) || isInvolved(victim) || ClockworkBody.state(victim) != ClockworkBody.NORMAL
                || Lasso.isLassoed(victim) || Poltergeist.body(victim) != PhantomFantasiaRegistry.BODY_GHOST
                || Psychosis.isInPsychosis(victim);
    }

    // ===== A disputa =====

    static void start(ServerPlayer attacker, ServerPlayer defender) {
        ServerLevel level = attacker.serverLevel();
        Duel duel = new Duel(attacker.getUUID(), defender.getUUID(), level.getGameTime());
        duel.key = randomKey(attacker, -1);
        duel.keyChangesAt = duel.startedAt + KEY_TICKS;
        DUELS.put(duel.attacker, duel);
        DUELS.put(duel.defender, duel);
        Poltergeist.setState(attacker, PhantomFantasiaRegistry.DUEL, DUEL_ID, PhantomFantasiaRegistry.DUEL_ATTACKER);
        Poltergeist.setState(defender, PhantomFantasiaRegistry.DUEL, DUEL_ID, PhantomFantasiaRegistry.DUEL_DEFENDER);
        freeze(attacker);
        freeze(defender);

        level.sendParticles(ParticleTypes.SOUL, attacker.getX(), attacker.getY() + 1.0, attacker.getZ(), 40, 0.4, 0.8, 0.4, 0.05);
        level.sendParticles(ParticleTypes.SCULK_SOUL, attacker.getX(), attacker.getY() + 1.0, attacker.getZ(), 15, 0.3, 0.6, 0.3, 0.03);
        level.playSound(null, attacker, duelMusic(attacker).get(), SoundSource.PLAYERS, MUSIC_VOLUME, 1.0f);
        defender.displayClientMessage(Component.literal("Você está sendo possuído!").withStyle(ChatFormatting.DARK_RED), true);
        showTitles(level.getServer(), duel);
    }

    private static int randomKey(ServerPlayer player, int previous) {
        int key;
        do {
            int pick = player.getRandom().nextInt(KEY_Z - KEY_A + 2);
            key = pick > KEY_Z - KEY_A ? KEY_SPACE : KEY_A + pick;
        } while (key == previous);
        return key;
    }

    private static String keyName(int key) {
        return key == KEY_SPACE ? "ESPAÇO" : String.valueOf((char) key);
    }

    // Parados: sem andar nem pular (o cliente também segura os comandos, ver PoltergeistClient)
    private static void freeze(ServerPlayer player) {
        Poltergeist.setModifier(player, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Poltergeist.setModifier(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static void unfreeze(ServerPlayer player) {
        Poltergeist.removeModifier(player, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID);
        Poltergeist.removeModifier(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID);
        Poltergeist.setState(player, PhantomFantasiaRegistry.DUEL, DUEL_ID, 0);
    }

    // Uma tecla de um dos dois (SpiritDuelKeyPayload)
    public static void onKey(ServerPlayer player, int key) {
        Duel duel = DUELS.get(player.getUUID());
        if (duel == null || (key != KEY_SPACE && (key < KEY_A || key > KEY_Z))) {
            return;
        }
        // Só os acertos contam; tecla errada não vale nada
        if (key != duel.key) {
            return;
        }
        if (player.getUUID().equals(duel.attacker)) {
            duel.attackerScore++;
        } else {
            duel.defenderScore++;
        }
        showTitles(player.server, duel);
    }

    private static void showTitles(MinecraftServer server, Duel duel) {
        long left = Math.max(0, duel.startedAt + DUEL_TICKS - server.overworld().getGameTime());
        String time = (left + 19) / 20 + "s";
        ServerPlayer attacker = server.getPlayerList().getPlayer(duel.attacker);
        ServerPlayer defender = server.getPlayerList().getPlayer(duel.defender);
        Component key = Component.literal(keyName(duel.key)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        if (attacker != null) {
            sendTitles(attacker, key, Component.literal("Tome o corpo!  Você " + duel.attackerScore + " x "
                    + duel.defenderScore + " Vítima  •  " + time).withStyle(ChatFormatting.AQUA));
        }
        if (defender != null) {
            sendTitles(defender, key, Component.literal("Lute pelo seu corpo!  Você " + duel.defenderScore + " x "
                    + duel.attackerScore + " Espírito  •  " + time).withStyle(ChatFormatting.RED));
        }
    }

    private static void sendTitles(ServerPlayer player, Component title, Component subtitle) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(0, TITLE_STAY_TICKS, 5));
        player.connection.send(new ClientboundSetTitleTextPacket(title));
        player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (UUID attackerId : List.copyOf(DUELS.keySet())) {
            Duel duel = DUELS.get(attackerId);
            if (duel == null || !attackerId.equals(duel.attacker)) {
                continue;
            }
            tickDuel(server, duel, now);
        }
        for (UUID attackerId : List.copyOf(HIJACKS.keySet())) {
            Hijack hijack = HIJACKS.get(attackerId);
            if (hijack == null || !attackerId.equals(hijack.attacker)) {
                continue;
            }
            ServerPlayer attacker = server.getPlayerList().getPlayer(hijack.attacker);
            if (attacker == null) {
                HIJACKS.remove(hijack.attacker);
                HIJACKS.remove(hijack.defender);
            } else if (now >= hijack.endsAt || server.getPlayerList().getPlayer(hijack.defender) == null) {
                endHijack(attacker, null, false);
            }
        }
    }

    private static void tickDuel(MinecraftServer server, Duel duel, long now) {
        ServerPlayer attacker = server.getPlayerList().getPlayer(duel.attacker);
        ServerPlayer defender = server.getPlayerList().getPlayer(duel.defender);
        if (attacker == null || defender == null || !attacker.isAlive() || !defender.isAlive()
                || attacker.level() != defender.level()) {
            endDuel(server, duel);
            if (attacker != null) {
                stopMusic(attacker);
            }
            return;
        }
        long elapsed = now - duel.startedAt;
        if (now >= duel.keyChangesAt) {
            duel.key = randomKey(attacker, duel.key);
            duel.keyChangesAt += KEY_TICKS;
            showTitles(server, duel);
        } else if (elapsed % 20 == 0) {
            showTitles(server, duel);
        }
        // Só no fim da disputa se decide quem fica com o corpo
        if (elapsed >= DUEL_TICKS) {
            if (duel.attackerScore > duel.defenderScore) {
                attackerWins(server, duel, attacker, defender);
            } else {
                attackerLoses(server, duel, attacker, defender);
            }
        }
    }

    private static void endDuel(MinecraftServer server, Duel duel) {
        DUELS.remove(duel.attacker);
        DUELS.remove(duel.defender);
        ServerPlayer attacker = server.getPlayerList().getPlayer(duel.attacker);
        ServerPlayer defender = server.getPlayerList().getPlayer(duel.defender);
        if (attacker != null) {
            unfreeze(attacker);
            Poltergeist.setCooldown(attacker, Poltergeist.PLAYER_COOLDOWN_TICKS);
        }
        if (defender != null) {
            unfreeze(defender);
        }
    }

    private static void attackerLoses(MinecraftServer server, Duel duel, ServerPlayer attacker, ServerPlayer defender) {
        endDuel(server, duel);
        attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, LOSS_EFFECT_TICKS, 2));
        attacker.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, LOSS_EFFECT_TICKS, 1));
        GhostlyComposition.destabilize(attacker);
        stopMusic(attacker);
        ServerLevel level = attacker.serverLevel();
        level.playSound(null, attacker, PhantomFantasiaRegistry.POLTERGEIST_FAIL.get(), SoundSource.PLAYERS, FAIL_VOLUME, 1.0f);
        level.sendParticles(ParticleTypes.SOUL, attacker.getX(), attacker.getY() + 1.0, attacker.getZ(), 25, 0.4, 0.8, 0.4, 0.03);
        sendTitles(attacker, Component.literal("Repelido!").withStyle(ChatFormatting.RED),
                Component.literal("Seu espírito foi desestabilizado").withStyle(ChatFormatting.GRAY));
        sendTitles(defender, Component.literal("Você resistiu!").withStyle(ChatFormatting.GREEN),
                Component.literal("O espírito foi expulso").withStyle(ChatFormatting.GRAY));
    }

    // Cada origem com o Poltergeist tem a sua música da disputa: a do Phantom Fantasia (Poltergeist) e a do Fragmentado
    // (Errante). Decidido pela skill usada, e não pela marca do Phantom Fantasia: o Fragmentado também tem essa marca (a
    // forma espectral dá as duas), então ela tocava a música do Phantom para ele também
    private static DeferredHolder<SoundEvent, SoundEvent> duelMusic(ServerPlayer attacker) {
        return Poltergeist.ERRANTE.equals(Poltergeist.skillName(attacker))
                ? PhantomFantasiaRegistry.FRAGMENTADO_DUEL : PhantomFantasiaRegistry.POLTERGEIST_DUEL;
    }

    // A música para para todo mundo por perto
    private static void stopMusic(ServerPlayer attacker) {
        ClientboundStopSoundPacket stop = new ClientboundStopSoundPacket(duelMusic(attacker).getId(), SoundSource.PLAYERS);
        for (ServerPlayer near : attacker.serverLevel().players()) {
            if (near.distanceToSqr(attacker) <= STOP_SOUND_RANGE * STOP_SOUND_RANGE) {
                near.connection.send(stop);
            }
        }
    }

    // ===== Os 15s no corpo da vítima =====

    private static void attackerWins(MinecraftServer server, Duel duel, ServerPlayer attacker, ServerPlayer defender) {
        endDuel(server, duel);
        Hijack hijack = new Hijack(attacker.getUUID(), defender.getUUID(), server.overworld().getGameTime() + HIJACK_TICKS);
        HIJACKS.put(hijack.attacker, hijack);
        HIJACKS.put(hijack.defender, hijack);

        // O inventário do Fantasma fica guardado (salvo com ele) e ele usa a hotbar de verdade da vítima
        Inventory own = attacker.getInventory();
        attacker.getPersistentData().put(STASH_TAG, own.save(new ListTag()));
        own.clearContent();
        // A hotbar da vítima entra nele: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(attacker);
        Inventory victim = defender.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            own.setItem(slot, victim.removeItemNoUpdate(slot));
        }
        own.selected = victim.selected;

        // O corpo: o lugar, a vida e a aparência dela
        ServerLevel level = defender.serverLevel();
        Vec3 pos = defender.position();
        attacker.resetFallDistance();
        attacker.teleportTo(level, pos.x, pos.y, pos.z, defender.getYRot(), defender.getXRot());
        Poltergeist.setBody(attacker, PhantomFantasiaRegistry.BODY_PLAYER);
        Poltergeist.setModifier(attacker, Attributes.MAX_HEALTH, Poltergeist.HEALTH_ID,
                defender.getMaxHealth() - Poltergeist.baseValue(attacker, Attributes.MAX_HEALTH), AttributeModifier.Operation.ADD_VALUE);
        attacker.setHealth(Math.min(defender.getHealth(), attacker.getMaxHealth()));
        Disguise disguise = new Disguise(PoltergeistDisguise.PLAYER, ResourceLocation.withDefaultNamespace("player"),
                new CompoundTag(), defender.getUUID(), defender.getGameProfile().getName(), EntityDimensions.scalable(0.6f, 1.8f),
                false);
        PoltergeistDisguise.setServer(attacker, disguise);
        DisguisePayload.broadcast(attacker, disguise);

        // A vítima fica sem corpo: um fantasma (a forma espectral, sem tocar em nada) flutuando até 10 blocos do chão
        // (o limite fica no cliente, GhostFlightClient) até ele voltar
        Poltergeist.setState(defender, PhantomFantasiaRegistry.HIJACKED, HIJACKED_ID, 1);
        Poltergeist.setModifier(defender, NeoForgeMod.CREATIVE_FLIGHT, HIJACKED_FLIGHT_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
        defender.getAbilities().flying = true;
        defender.onUpdateAbilities();
        SpectralForm.forgetTargets(defender);

        sendTitles(attacker, Component.literal("O corpo é seu!").withStyle(ChatFormatting.DARK_AQUA),
                Component.literal("Por " + HIJACK_TICKS / 20 + " segundos").withStyle(ChatFormatting.GRAY));
        sendTitles(defender, Component.literal("Seu corpo foi tomado!").withStyle(ChatFormatting.DARK_RED),
                Component.literal("Ele volta em " + HIJACK_TICKS / 20 + " segundos").withStyle(ChatFormatting.GRAY));
    }

    // O corpo volta para a vítima. bodyDeath: o que matou o corpo (a vítima morre de verdade); dying: o Fantasma está
    // morrendo de verdade (o espírito zerou), então a vida dele não é mexida
    static void endHijack(ServerPlayer attacker, @Nullable DamageSource bodyDeath, boolean dying) {
        Hijack hijack = HIJACKS.remove(attacker.getUUID());
        if (hijack == null) {
            return;
        }
        HIJACKS.remove(hijack.defender);
        MinecraftServer server = attacker.server;
        ServerPlayer defender = server.getPlayerList().getPlayer(hijack.defender);
        ServerLevel level = attacker.serverLevel();
        Vec3 pos = attacker.position();
        float bodyHealth = attacker.getHealth();

        // O que sobrou da hotbar volta para ela (não conta como chegada proibida do Cristal de Ygvar)
        if (defender != null) {
            YgvarRestriction.allowArrivals(defender);
        }
        Inventory own = attacker.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            ItemStack stack = own.removeItemNoUpdate(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (defender != null && defender.getInventory().getItem(slot).isEmpty()) {
                defender.getInventory().setItem(slot, stack);
            } else if (defender != null) {
                defender.getInventory().placeItemBackInInventory(stack);
            } else {
                attacker.drop(stack, false);
            }
        }
        restoreStash(attacker);
        // A música da disputa tocou o tempo todo no corpo dela: para quando ele sai
        stopMusic(attacker);

        Poltergeist.removeModifier(attacker, Attributes.MAX_HEALTH, Poltergeist.HEALTH_ID);
        Poltergeist.setBody(attacker, PhantomFantasiaRegistry.BODY_GHOST);
        PoltergeistDisguise.setServer(attacker, null);
        DisguisePayload.broadcast(attacker, null);
        if (!dying) {
            attacker.setHealth(attacker.getMaxHealth());
        }
        SpectralForm.forgetTargets(attacker);
        level.sendParticles(ParticleTypes.SOUL, pos.x, pos.y + 1.0, pos.z, 25, 0.3, 0.6, 0.3, 0.03);

        if (defender != null) {
            restoreDefender(defender);
            defender.resetFallDistance();
            defender.teleportTo(level, pos.x, pos.y, pos.z, attacker.getYRot(), attacker.getXRot());
            if (bodyDeath != null) {
                defender.hurt(new DamageSource(bodyDeath.typeHolder(), bodyDeath.getDirectEntity(), bodyDeath.getEntity()), Float.MAX_VALUE);
                if (defender.isAlive()) {
                    defender.kill();
                }
            } else {
                defender.setHealth(Math.max(1.0f, Math.min(bodyHealth, defender.getMaxHealth())));
                defender.displayClientMessage(Component.literal("Você recuperou o seu corpo").withStyle(ChatFormatting.GREEN), true);
            }
        }
        if (!dying) {
            attacker.displayClientMessage(Component.literal(bodyDeath != null ? "O corpo morreu! Você voltou a ser um espírito"
                    : "O corpo voltou para o dono").withStyle(ChatFormatting.GRAY), true);
        }
    }

    private static void restoreStash(ServerPlayer attacker) {
        CompoundTag data = attacker.getPersistentData();
        if (!data.contains(STASH_TAG)) {
            return;
        }
        // O inventário guardado volta: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(attacker);
        Inventory inventory = attacker.getInventory();
        // O que ainda estiver nele (pego no caminho) não se perde
        List<ItemStack> leftovers = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!inventory.getItem(slot).isEmpty()) {
                leftovers.add(inventory.removeItemNoUpdate(slot));
            }
        }
        inventory.load(data.getList(STASH_TAG, Tag.TAG_COMPOUND));
        data.remove(STASH_TAG);
        for (ItemStack stack : leftovers) {
            inventory.placeItemBackInInventory(stack);
        }
    }

    private static void restoreDefender(ServerPlayer defender) {
        Poltergeist.setState(defender, PhantomFantasiaRegistry.HIJACKED, HIJACKED_ID, 0);
        Poltergeist.removeModifier(defender, NeoForgeMod.CREATIVE_FLIGHT, HIJACKED_FLIGHT_ID);
        if (defender.getAbilities().flying && !defender.mayFly()) {
            defender.getAbilities().flying = false;
            defender.onUpdateAbilities();
        }
    }

    // ===== Ninguém interrompe a disputa =====

    // Os dois não levam dano de fora durante a disputa (só o void e o /kill)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player && duelRole(player) != 0
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // Nem dá para mexer neles (laçar, montar, trocar...)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof Player target && duelRole(target) != 0) {
            event.setCanceled(true);
        }
    }

    // Sem corpo, a vítima não mexe em nada, nem com o clique direito (portas, botões, baús); nos dois lados, para nem
    // começar o clique
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (isHijacked(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // No corpo da vítima ele não pega itens nem XP do chão (o inventário dele está guardado)
    @SubscribeEvent
    public static void onItemPickup(ItemEntityPickupEvent.Pre event) {
        if (Poltergeist.body(event.getPlayer()) == PhantomFantasiaRegistry.BODY_PLAYER) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onXpPickup(PlayerXpEvent.PickupXp event) {
        if (Poltergeist.body(event.getEntity()) == PhantomFantasiaRegistry.BODY_PLAYER) {
            event.setCanceled(true);
        }
    }

    // ===== Saída, volta e desligamento =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Duel duel = DUELS.get(player.getUUID());
        if (duel != null) {
            ServerPlayer attacker = player.server.getPlayerList().getPlayer(duel.attacker);
            endDuel(player.server, duel);
            if (attacker != null) {
                stopMusic(attacker);
            }
        }
        Hijack hijack = HIJACKS.get(player.getUUID());
        if (hijack != null) {
            ServerPlayer attacker = player.server.getPlayerList().getPlayer(hijack.attacker);
            if (attacker != null) {
                endHijack(attacker, null, false);
            }
        }
    }

    // Se algo deu errado (o servidor caiu no meio): o Fantasma volta ao inventário dele (o estado de fantasma da vítima
    // e o voo dela são temporários e já somem sozinhos)
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (data.contains(STASH_TAG) && !HIJACKS.containsKey(player.getUUID())) {
            // O que ficou com ele era a hotbar da vítima: cai ali
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.removeItemNoUpdate(slot);
                if (!stack.isEmpty()) {
                    player.drop(stack, false);
                }
            }
            restoreStash(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        for (Hijack hijack : List.copyOf(HIJACKS.values())) {
            ServerPlayer attacker = server.getPlayerList().getPlayer(hijack.attacker);
            if (attacker != null) {
                endHijack(attacker, null, false);
            }
        }
        for (Duel duel : List.copyOf(DUELS.values())) {
            endDuel(server, duel);
        }
    }
}
