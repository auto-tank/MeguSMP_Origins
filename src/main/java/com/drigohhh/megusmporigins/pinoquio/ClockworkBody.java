package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.entity.pinoquio.DroppedHeartEntity;
import com.drigohhh.megusmporigins.entity.pinoquio.PinocchioStatueEntity;
import com.drigohhh.megusmporigins.item.pinoquio.ClockworkHeartItem;
import com.drigohhh.megusmporigins.pinoquio.HeartRecords.Record;
import com.drigohhh.megusmporigins.pinoquio.compat.CpmCompat;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.sculkdemon.SubterraneanHaunt;
import com.drigohhh.megusmporigins.util.PymScaling;
import com.drigohhh.megusmporigins.util.ReviveHealing;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Posso me mexer! Posso falar!: o corpo de corda do Pinóquio. O NeoOrigins só dá o atributo megusmp_origins:clockwork_body;
// daqui para frente é o MeguSMP Origins. A morte comum não acontece (onDeathFirst: antes do PlayerRevive, que o deixaria caído);
// só o vazio, o /kill e a perda do Órgão P matam de vez.
// - Petrificado: estátua no próprio ponto de vista (sem andar, girar a câmera ou agir; ver ClockworkBodyClient), mundo
//   em preto e branco, sem cura e nada o machuca (ver ClockworkRules). O Órgão P salta do peito (ver HeartTracker).
// - Outro jogador clica nele com o botão direito segurando o Órgão P: ele revive na hora, como com um totem.
// - Depois de 20s, apertar espaço (ou alguém tentar apagar o Órgão P, a qualquer momento) o transforma no
//   coração: o corpo fica como estátua (PinocchioStatueEntity) e ele aparece onde o Órgão P estiver, num estouro de
//   fogo de artifício sem dono.
// - Na forma de coração: hitbox e olhos de 1 bloco, com degrau, alcances e queda segura na mesma proporção e o pulo
//   normal (o desenho é o do modelo do coração no CPM, do tamanho em que foi feito; ver CpmCompat), 1 coração e
//   Velocidade II.
//   O inventário fica guardado no próprio jogador até ele voltar; o coração tem um espaço só (o primeiro da barra),
//   com o qual pega itens, mexe em baús e usa o que segurar. Botão direito na estátua o devolve ao corpo, como
//   um totem. Se a forma de coração morre (vazio ou /kill), o corpo morre junto e os itens caem na estátua.
// - O tamanho da forma de coração vem do Pym (com o Pehkui por baixo; ver PymScaling), o que também afina a voz no
//   Simple Voice Chat: o desenho, a velocidade, o pulo, a vida, o empurrão e a quebra de blocos são compensados para
//   ficarem como antes; alcance e degrau encolhem junto. Sem o Pym e o Pehkui, a hitbox e os olhos de 1 bloco vêm de
//   ClockworkRules.onSize e o degrau, os alcances e a queda segura de modificadores.
// No Evoluído ("Sou um menino de verdade?"): o Órgão P que cai no vazio volta sozinho ao peito e ele revive na hora (se
// estiver offline, ao entrar); a forma de coração que cai no vazio volta ao corpo e revive. Só o corpo caindo no vazio
// (ou o /kill, ou a estátua perdida) mata de vez. Ao parar, a Forma Verdadeira acaba (TrueForm.stop).
// O estado chega aos clientes pelo atributo megusmp_origins:clockwork_state; o que precisa sobreviver a logout e reinício fica
// em HeartRecords.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ClockworkBody {
    public static final int NORMAL = 0;
    public static final int PETRIFIED = 1;
    public static final int CAN_BECOME_HEART = 2;
    public static final int HEART_FORM = 3;

    private static final int BECOME_HEART_DELAY = 20 * 20;
    // Forma de coração com 1 bloco de altura (o jogador tem 1,8): a hitbox e os olhos (ver ClockworkRules.onSize)...
    public static final float HEART_HEIGHT_FACTOR = 1.0f / 1.8f;
    // ...e degrau, alcances e queda segura na mesma proporção (× 0,5556), como a Forma Alongada do Sculk Demon faz para
    // cima. O pulo fica o de um jogador normal (1,25 bloco): o proporcional (0,70) não subia nem 1 bloco.
    private static final double HEART_MAX_HEALTH = 2.0;
    // Depois dos 20s: um pulo mínimo, só para o servidor perceber o espaço (ele mal sai do chão)
    private static final double BECOME_HEART_JUMP = 0.1;
    // Espera o CPM terminar de sincronizar os modelos no login antes de pôr o do coração
    private static final int CPM_LOGIN_DELAY = 40;
    private static final int MESSAGE_INTERVAL = 20;
    private static final String STASH_TAG = "megusmp_origins_heart_stash";
    // Marca de quem ficou pequeno pelo Pym (para desfazer mesmo se o jogo fechou no meio)
    private static final String HEART_PYM_TAG = "megusmp_origins_heart_pym_size";
    // O que o Pehkui mudaria com o tamanho e deve ficar como antes na forma de coração
    private static final List<String> HEART_COMPENSATED = List.of("pehkui:model_width", "pehkui:model_height",
            "pehkui:motion", "pehkui:jump_height", "pehkui:health", "pehkui:knockback", "pehkui:mining_speed");
    // O estouro de fogo de artifício: o volume dos sons dele só faz eles serem ouvidos de longe, como uma explosão
    static final float BURST_VOLUME = 4.0f;
    private static final String HARMLESS_FIREWORK_TAG = "megusmp_origins_harmless_firework";

    private static final ResourceLocation STATE_ID = id("clockwork_state");
    private static final ResourceLocation FROZEN_SPEED_ID = id("clockwork_frozen_speed");
    private static final ResourceLocation FROZEN_JUMP_ID = id("clockwork_frozen_jump");
    private static final ResourceLocation FROZEN_SWIM_ID = id("clockwork_frozen_swim");
    private static final ResourceLocation HEART_HEALTH_ID = id("clockwork_heart_health");
    private static final ResourceLocation HEART_STEP_ID = id("clockwork_heart_step");
    private static final ResourceLocation HEART_ENTITY_REACH_ID = id("clockwork_heart_entity_reach");
    private static final ResourceLocation HEART_BLOCK_REACH_ID = id("clockwork_heart_block_reach");
    private static final ResourceLocation HEART_SAFE_FALL_ID = id("clockwork_heart_safe_fall");

    // Forma de coração esperando o CPM ficar pronto depois do login (só no servidor)
    private static final Set<UUID> PENDING_MODEL = new HashSet<>();

    private ClockworkBody() {}

    // Vale nos dois lados: os atributos são sincronizados com todos os clientes
    public static boolean isClockwork(Player player) {
        return player.getAttributeValue(PinoquioRegistry.CLOCKWORK_BODY) > 0;
    }

    public static int state(Player player) {
        return (int) player.getAttributeValue(PinoquioRegistry.CLOCKWORK_STATE);
    }

    public static boolean isPetrified(Player player) {
        int state = state(player);
        return state == PETRIFIED || state == CAN_BECOME_HEART;
    }

    public static boolean isHeartForm(Player player) {
        return state(player) == HEART_FORM;
    }

    // Só poses "paradas": voando de elytra, girando com tridente ou dormindo, ele fica de pé
    public static Pose frozenPose(Pose pose) {
        return pose == Pose.CROUCHING || pose == Pose.SWIMMING ? pose : Pose.STANDING;
    }

    // Petrifica na hora, como uma morte comum (para testes; a morte chama petrify direto)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_petrify")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    petrify(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // ===== Petrificar =====

    // O corpo para (a morte comum já foi impedida, com a vida no mínimo; ver onDeathFirst)
    private static void petrify(ServerPlayer player) {
        if (!isClockwork(player) || state(player) != NORMAL) {
            return;
        }
        MinecraftServer server = player.server;
        Record record = HeartRecords.get(server).start(player.getUUID(), player.getGameProfile().getName(), UUID.randomUUID());
        record.petrifiedAt = server.overworld().getGameTime();
        record.pose = frozenPose(player.getPose());

        player.stopRiding();
        player.stopFallFlying();
        if (player.isSleeping()) {
            player.stopSleeping();
        }
        player.clearFire();
        player.setForcedPose(record.pose);
        setState(player, PETRIFIED);
        applyFreeze(player, false);
        // A corda do Dar Corda desenrola: sem buffs nem motor zumbindo na estátua; a Forma Verdadeira acaba
        WindUp.unwind(player);
        TrueForm.stop(player);
        record.evolved = PainBar.isEvolved(player);
        HeartRecords.get(server).setDirty();
        SubterraneanHaunt.dropAggro(player.serverLevel(), player);
        ejectHeart(player, record);
        player.displayClientMessage(Component.literal("Seu corpo parou! O Órgão P saltou do seu peito")
                .withStyle(ChatFormatting.DARK_RED), true);
    }

    // O Órgão P salta do peito
    private static void ejectHeart(ServerPlayer player, Record record) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        double chest = player.getY() + player.getBbHeight() * 0.7;
        DroppedHeartEntity heart = new DroppedHeartEntity(level, player.getX(), chest, player.getZ(),
                ClockworkHeartItem.create(player, record.life));
        heart.setDeltaMovement(random.nextGaussian() * 0.1, 0.35, random.nextGaussian() * 0.1);
        heart.setPickupDelay(DroppedHeartEntity.PICKUP_DELAY);
        level.addFreshEntity(heart);
        HeartTracker.onGround(heart);

        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), chest, player.getZ(), 20, 0.25, 0.3, 0.25, 0.15);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), chest, player.getZ(), 8, 0.2, 0.3, 0.2, 0.02);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0f, 0.8f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8f, 1.4f);
    }

    // Parado: sem andar, nadar ou pular. Depois dos 20s, o pulo mínimo que avisa o espaço.
    private static void applyFreeze(ServerPlayer player, boolean canBecomeHeart) {
        setModifier(player, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, NeoForgeMod.SWIM_SPEED, FROZEN_SWIM_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        double jump = valueWithout(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID);
        double factor = canBecomeHeart && jump > 0 ? BECOME_HEART_JUMP / jump - 1 : -1.0;
        setModifier(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID, factor, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static void removeFreeze(ServerPlayer player) {
        removeModifier(player, Attributes.MOVEMENT_SPEED, FROZEN_SPEED_ID);
        removeModifier(player, NeoForgeMod.SWIM_SPEED, FROZEN_SWIM_ID);
        removeModifier(player, Attributes.JUMP_STRENGTH, FROZEN_JUMP_ID);
    }

    // ===== Reviver =====

    // Outro jogador devolveu o Órgão P: botão direito no corpo petrificado com ele na mão. No cliente o evento só
    // confirma o clique (para o braço balançar); quem decide é o servidor, que confere se aquela cópia ainda vale.
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Player owner) || !isPetrified(owner)
                || !HeartTracker.isHeartOf(event.getItemStack(), owner.getUUID())) {
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (owner instanceof ServerPlayer serverOwner && HeartTracker.recordOf(serverOwner.server, event.getItemStack()) != null) {
            event.getItemStack().shrink(1);
            revive(serverOwner);
        }
    }

    // A forma de coração clicou com o botão direito na própria estátua: volta para o corpo, na pose e no lugar dela
    public static void returnToBody(ServerPlayer player, PinocchioStatueEntity statue) {
        player.teleportTo(player.serverLevel(), statue.getX(), statue.getY(), statue.getZ(), statue.getYRot(), statue.getXRot());
        statue.discard();
        revive(player);
    }

    // Volta ao normal como com um Totem da Imortalidade. A animação do item na tela (com o Órgão P no lugar do totem)
    // é feita pelo próprio cliente quando o estado dele volta ao normal (ver ClockworkBodyClient).
    private static void revive(ServerPlayer owner) {
        HeartRecords records = HeartRecords.get(owner.server);
        Record record = records.get(owner.getUUID());
        if (record != null && record.heartForm) {
            leaveHeartForm(owner);
            restoreStash(owner);
        }
        removeFreeze(owner);
        owner.setForcedPose(null);
        setState(owner, NORMAL);
        owner.refreshDimensions();
        records.remove(owner.getUUID());

        // 1 de vida, Regeneração IV até a vida encher, Absorção II e Resistência ao Fogo (ver ReviveHealing)
        ReviveHealing.apply(owner);
        ServerLevel level = owner.serverLevel();
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, owner.getX(), owner.getY() + owner.getBbHeight() * 0.5,
                owner.getZ(), 60, 0.4, 0.6, 0.4, 0.5);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    // ===== Virar o coração =====

    // Depois dos 20s, o espaço: o servidor percebe o pulinho
    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && state(player) == CAN_BECOME_HEART) {
            becomeHeart(player);
        }
    }

    // Tentaram apagar o Órgão P (lixeira, /kill, /clear, baú do End...): o dono vira o coração na hora, mesmo antes dos
    // 20s; se ele estiver offline, assim que entrar
    static void onHeartDeleted(MinecraftServer server, Record record) {
        ServerPlayer owner = server.getPlayerList().getPlayer(record.owner);
        if (owner != null) {
            becomeHeart(owner);
        } else {
            record.becomeHeartOnLogin = true;
            HeartRecords.get(server).setDirty();
        }
    }

    // O corpo fica para trás como estátua e ele aparece onde o Órgão P estiver
    static void becomeHeart(ServerPlayer owner) {
        HeartRecords records = HeartRecords.get(owner.server);
        Record record = records.get(owner.getUUID());
        if (record == null || record.heartForm) {
            return;
        }
        HeartTracker.Spot spot = HeartTracker.takeHeart(owner.server, record);

        // A estátua veste e segura cópias do que ele tinha (o inventário de verdade fica guardado)
        ServerLevel bodyLevel = owner.serverLevel();
        PinocchioStatueEntity statue = PinocchioStatueEntity.create(owner);
        bodyLevel.addFreshEntity(statue);
        record.statue = statue.getUUID();
        record.statueDimension = bodyLevel.dimension();
        record.statuePosition = owner.position();
        record.statueLost = false;
        record.heartForm = true;
        // Qualquer cópia que tenha sobrado do Órgão P vira pó
        record.life = UUID.randomUUID();
        record.where = HeartRecords.Where.UNKNOWN;
        record.heartEntity = null;
        records.setDirty();

        stashInventory(owner);
        removeFreeze(owner);
        owner.setForcedPose(null);
        setState(owner, HEART_FORM);
        applyHeartForm(owner);
        // Também de dentro do The Hollow, que só deixa sair para o Overworld
        TheHollow.leaveFreely(() -> owner.teleportTo(spot.level(), spot.pos().x, spot.pos().y, spot.pos().z,
                owner.getYRot(), owner.getXRot()));
        CpmCompat.setHeartModel(owner);
        fireworkBurst(spot.level(), spot.pos(), false);
        spot.level().playSound(null, spot.pos().x, spot.pos().y, spot.pos().z, PinoquioRegistry.HEART_LEGS.get(),
                SoundSource.PLAYERS, BURST_VOLUME, 1.0f);
        owner.displayClientMessage(Component.literal("Você virou o coração! Volte ao seu corpo")
                .withStyle(ChatFormatting.GOLD), true);
    }

    // Hitbox e olhos de 1 bloco (ClockworkRules.onSize), sem encolher o desenho. De pé (ou agachado com o shift, ver
    // ClockworkRules): o vanilla escolhe a pose achando que ele ainda tem 1,8 de altura e o faria rastejar num túnel de
    // 1 bloco, onde ele cabe de pé.
    private static void applyHeartForm(ServerPlayer player) {
        player.setForcedPose(Pose.STANDING);
        if (heartUsesPym()) {
            // O Pehkui encolhe junto a hitbox, os olhos, o degrau, os alcances e a queda
            PymScaling.apply(player, HEART_HEIGHT_FACTOR, HEART_COMPENSATED);
            player.getPersistentData().putBoolean(HEART_PYM_TAG, true);
        } else {
            double shrink = HEART_HEIGHT_FACTOR - 1.0;
            setModifier(player, Attributes.STEP_HEIGHT, HEART_STEP_ID, shrink, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            setModifier(player, Attributes.ENTITY_INTERACTION_RANGE, HEART_ENTITY_REACH_ID, shrink,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            setModifier(player, Attributes.BLOCK_INTERACTION_RANGE, HEART_BLOCK_REACH_ID, shrink,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            setModifier(player, Attributes.SAFE_FALL_DISTANCE, HEART_SAFE_FALL_ID, shrink,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        player.refreshDimensions();
        double maxHealth = valueWithout(player, Attributes.MAX_HEALTH, HEART_HEALTH_ID);
        if (maxHealth > 0) {
            setModifier(player, Attributes.MAX_HEALTH, HEART_HEALTH_ID, HEART_MAX_HEALTH / maxHealth - 1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        player.setHealth(player.getMaxHealth());
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, MobEffectInstance.INFINITE_DURATION, 1, false, false, true));
    }

    // A hitbox e os olhos de jogador voltam quando o estado deixa de ser a forma de coração (ver revive)
    private static void leaveHeartForm(ServerPlayer player) {
        resetHeartPym(player);
        removeModifier(player, Attributes.MAX_HEALTH, HEART_HEALTH_ID);
        removeModifier(player, Attributes.STEP_HEIGHT, HEART_STEP_ID);
        removeModifier(player, Attributes.ENTITY_INTERACTION_RANGE, HEART_ENTITY_REACH_ID);
        removeModifier(player, Attributes.BLOCK_INTERACTION_RANGE, HEART_BLOCK_REACH_ID);
        removeModifier(player, Attributes.SAFE_FALL_DISTANCE, HEART_SAFE_FALL_ID);
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        PENDING_MODEL.remove(player.getUUID());
        CpmCompat.resetModel(player);
    }

    // O tamanho da forma de coração vem do Pym (com o Pehkui por baixo, que deixa compensar o desenho e o resto). Vale
    // nos dois lados: os dois têm os mesmos mods
    public static boolean heartUsesPym() {
        return PymScaling.available();
    }

    private static void resetHeartPym(ServerPlayer player) {
        if (player.getPersistentData().getBoolean(HEART_PYM_TAG)) {
            PymScaling.reset(player, HEART_COMPENSATED);
            player.getPersistentData().remove(HEART_PYM_TAG);
        }
    }

    // Um estouro de fogo de artifício sem dono, ali mesmo: ao virar o coração, onde ele aparece, com o dano normal de
    // fogo de artifício em quem estiver perto (ele mesmo, em forma de coração, não sente nada); no Dar Corda, em cima
    // dele, inofensivo (ver onHarmlessFirework). O som principal (o coração criando pernas, o buff) fica com quem chama.
    static void fireworkBurst(ServerLevel level, Vec3 pos, boolean harmless) {
        ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        rocket.set(DataComponents.FIREWORKS, new Fireworks(0, List.of(new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL,
                IntList.of(DyeColor.RED.getFireworkColor(), DyeColor.ORANGE.getFireworkColor()),
                IntList.of(DyeColor.YELLOW.getFireworkColor()), true, true))));
        FireworkRocketEntity firework = new FireworkRocketEntity(level, pos.x, pos.y + 0.5, pos.z, rocket);
        // Explode no primeiro tick, ali mesmo (o vanilla o faria subir um pouco antes)
        CompoundTag tag = firework.saveWithoutId(new CompoundTag());
        tag.putInt("LifeTime", 0);
        firework.load(tag);
        if (harmless) {
            firework.getPersistentData().putBoolean(HARMLESS_FIREWORK_TAG, true);
        }
        level.addFreshEntity(firework);

        // O estrondo vanilla do foguete é tocado pelo cliente (na categoria Ambiente) e só para quem já recebeu o
        // foguete: quem acabou de ser levado para longe, como o próprio Pinóquio, ainda não tem os chunks dali. Por isso
        // o estrondo (o som de quem chama), o clarão, a fumaça da explosão e as faíscas vão direto do servidor, para todo
        // mundo por perto, na categoria Jogadores. Não quebra nenhum bloco.
        level.sendParticles(ParticleTypes.FLASH, pos.x, pos.y + 0.5, pos.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.EXPLOSION, pos.x, pos.y + 0.5, pos.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.FIREWORK, pos.x, pos.y + 0.5, pos.z, 40, 0.3, 0.3, 0.3, 0.25);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 3.0f, 1.0f);
    }

    // O foguete do Dar Corda não fere ninguém (nem empurra: o dano nem chega a acontecer)
    @SubscribeEvent
    public static void onHarmlessFirework(LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof FireworkRocketEntity firework
                && firework.getPersistentData().getBoolean(HARMLESS_FIREWORK_TAG)) {
            event.setCanceled(true);
        }
    }

    // Na forma de coração o inventário dele fica guardado no próprio jogador (salvo com ele); o coração usa só o
    // primeiro espaço da barra (ver ClockworkRules), e o que estiver nele volta junto quando ele recupera o corpo
    private static void stashInventory(ServerPlayer player) {
        player.getPersistentData().put(STASH_TAG, player.getInventory().save(new ListTag()));
        player.getInventory().clearContent();
    }

    private static void restoreStash(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(STASH_TAG)) {
            return;
        }
        // O inventário guardado volta: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(player);
        Inventory inventory = player.getInventory();
        // O que ele tiver ganhado no caminho (nada, a princípio) não se perde
        List<ItemStack> gained = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (!inventory.getItem(i).isEmpty()) {
                gained.add(inventory.getItem(i).copy());
            }
        }
        inventory.load(data.getList(STASH_TAG, Tag.TAG_COMPOUND));
        data.remove(STASH_TAG);
        for (ItemStack stack : gained) {
            inventory.placeItemBackInInventory(stack);
        }
    }

    // A estátua só existe enquanto o dono anda como o coração
    public static boolean isActiveStatue(PinocchioStatueEntity statue) {
        UUID owner = statue.getOwnerUUID();
        MinecraftServer server = statue.getServer();
        if (owner == null || server == null) {
            return false;
        }
        Record record = HeartRecords.get(server).get(owner);
        return record != null && record.heartForm && statue.getUUID().equals(record.statue);
    }

    // ===== Morrer de vez =====

    // O Órgão P caiu no vazio: o dono morre de vez; se estiver offline, assim que entrar
    static void onHeartLost(MinecraftServer server, Record record) {
        ServerPlayer owner = server.getPlayerList().getPlayer(record.owner);
        // Evoluído: a vontade de viver traz o Órgão P de volta ao peito
        if (record.evolved && !record.heartForm) {
            if (owner != null) {
                heartReturned(owner);
            } else {
                record.revivesOnLogin = true;
                HeartRecords.get(server).setDirty();
            }
            return;
        }
        if (owner != null) {
            dieForGood(owner);
        } else {
            record.diesOnLogin = true;
            HeartRecords.get(server).setDirty();
        }
    }

    // A estátua foi levada para outro lugar (o fim do Hollow Break a devolve com o dono): anota onde ela está agora
    public static void onStatueMoved(PinocchioStatueEntity statue) {
        MinecraftServer server = statue.getServer();
        UUID owner = statue.getOwnerUUID();
        Record record = server == null || owner == null ? null : HeartRecords.get(server).get(owner);
        if (record != null && record.heartForm && statue.getUUID().equals(record.statue)) {
            record.statueDimension = statue.level().dimension();
            record.statuePosition = statue.position();
            HeartRecords.get(server).setDirty();
        }
    }

    // A estátua caiu no vazio ou levou /kill: o dono morre de vez no próximo tick em que estiver online
    public static void onStatueLost(PinocchioStatueEntity statue) {
        MinecraftServer server = statue.getServer();
        UUID owner = statue.getOwnerUUID();
        if (server == null || owner == null) {
            return;
        }
        Record record = HeartRecords.get(server).get(owner);
        if (record != null && record.heartForm && statue.getUUID().equals(record.statue)) {
            record.statueLost = true;
            HeartRecords.get(server).setDirty();
        }
    }

    // Evoluído: o Órgão P voltou sozinho ao peito (caiu no vazio): revive na hora
    private static void heartReturned(ServerPlayer owner) {
        revive(owner);
        owner.displayClientMessage(Component.literal("Seu coração voltou ao peito").withStyle(ChatFormatting.GOLD), true);
    }

    // Evoluído: a forma de coração caiu no vazio e volta ao corpo, revivendo nele. Sem a estátua (perdida), não há corpo
    // para voltar: devolve false e ele morre de vez
    private static boolean returnFromVoid(ServerPlayer player, Record record) {
        ServerLevel statueLevel = player.server.getLevel(record.statueDimension);
        if (record.statueLost || statueLevel == null) {
            return false;
        }
        Vec3 pos = record.statuePosition;
        statueLevel.getChunkAt(BlockPos.containing(pos));
        Entity statue = record.statue == null ? null : statueLevel.getEntity(record.statue);
        float yaw = statue != null ? statue.getYRot() : player.getYRot();
        float pitch = statue != null ? statue.getXRot() : player.getXRot();
        if (statue != null) {
            statue.discard();
        }
        player.setHealth(1.0f);
        player.resetFallDistance();
        player.setDeltaMovement(Vec3.ZERO);
        TheHollow.leaveFreely(() -> player.teleportTo(statueLevel, pos.x, pos.y, pos.z, yaw, pitch));
        revive(player);
        player.displayClientMessage(Component.literal("Você voltou ao seu corpo").withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    // Passa por tudo que protege (tipo de dano megusmp_origins:heart_lost, que passa por invulnerabilidade; ver onDeathFirst)
    private static void dieForGood(ServerPlayer player) {
        player.hurt(player.damageSources().source(PinoquioRegistry.HEART_LOST), Float.MAX_VALUE);
    }

    // A morte, antes de qualquer outro mod: HIGHEST, e registrado antes do PlayerRevive (também HIGHEST), que deixaria o
    // Pinóquio caído no lugar. A morte comum não acontece: a vida fica no mínimo e o corpo para (petrify). Só o que passa
    // por invulnerabilidade (o vazio, o /kill e a perda do Órgão P) mata de vez; com o PlayerRevive instalado, essa morte
    // é refeita pelo tipo de dano dele, que ele deixa passar.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeathFirst(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isClockwork(player)) {
            return;
        }
        DamageSource source = event.getSource();
        // Evoluído: a forma de coração que cai no vazio volta ao corpo (a estátua que sobrar vira pó sozinha)
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD) && isHeartForm(player)) {
            Record record = HeartRecords.get(player.server).get(player.getUUID());
            if (record != null && record.evolved && returnFromVoid(player, record)) {
                event.setCanceled(true);
                return;
            }
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(PlayerReviveCompat.BLED_TO_DEATH)) {
            if (PlayerReviveCompat.wouldDown(player, source)) {
                event.setCanceled(true);
                PlayerReviveCompat.dieForGood(player, source);
            }
            return;
        }
        event.setCanceled(true);
        player.setHealth(1.0f);
        petrify(player);
    }

    // LOWEST: só conta mortes que ninguém impediu (as comuns já viraram estátua em onDeathFirst)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        HeartRecords records = HeartRecords.get(player.server);
        Record record = records.get(player.getUUID());
        if (record == null) {
            return;
        }
        if (record.heartForm) {
            dieAsHeart(player, record);
        }
        // As cópias do Órgão P que sobraram viram pó
        records.remove(player.getUUID());
    }

    // A forma de coração morreu: o corpo morre junto. O inventário guardado volta e ele é levado até a estátua antes de
    // morrer, para os itens (ou o corpo do mod Corpse) caírem lá.
    private static void dieAsHeart(ServerPlayer player, Record record) {
        leaveHeartForm(player);
        restoreStash(player);
        ServerLevel statueLevel = player.server.getLevel(record.statueDimension);
        if (statueLevel == null || record.statueLost) {
            return;
        }
        Entity statue = record.statue == null ? null : statueLevel.getEntity(record.statue);
        if (statue != null) {
            statue.discard();
        }
        Vec3 pos = record.statuePosition;
        if (statueLevel == player.serverLevel()) {
            player.teleportTo(pos.x, pos.y, pos.z);
        } else {
            dropInventoryAt(player, statueLevel, pos);
        }
    }

    // A estátua está em outra dimensão: os itens vão para lá direto
    private static void dropInventoryAt(ServerPlayer player, ServerLevel level, Vec3 pos) {
        level.getChunkAt(BlockPos.containing(pos));
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.removeItemNoUpdate(i);
            if (!stack.isEmpty()) {
                ItemEntity item = new ItemEntity(level, pos.x, pos.y + 0.5, pos.z, stack);
                item.setDefaultPickUpDelay();
                level.addFreshEntity(item);
            }
        }
    }

    // ===== Tick, login e logout =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        HeartRecords records = HeartRecords.get(server);
        if (records.all().isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        for (Record record : List.copyOf(records.all())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(record.owner);
            if (owner == null || !owner.isAlive()) {
                continue;
            }
            if (record.heartForm) {
                tickHeartForm(owner, record, now);
            } else {
                tickPetrified(owner, record, now);
            }
        }
        HeartTracker.scan(server);
    }

    private static void tickPetrified(ServerPlayer owner, Record record, long now) {
        long elapsed = now - record.petrifiedAt;
        if (state(owner) == PETRIFIED && elapsed >= BECOME_HEART_DELAY) {
            setState(owner, CAN_BECOME_HEART);
            applyFreeze(owner, true);
        }
        if (now % MESSAGE_INTERVAL == 0) {
            SubterraneanHaunt.dropAggro(owner.serverLevel(), owner);
            owner.displayClientMessage(state(owner) == CAN_BECOME_HEART
                    ? Component.literal("Aperte ESPAÇO para virar o coração").withStyle(ChatFormatting.GOLD)
                    : Component.literal("Você poderá virar o coração em " + (BECOME_HEART_DELAY - elapsed + 19) / 20 + "s")
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    private static void tickHeartForm(ServerPlayer owner, Record record, long now) {
        if (record.statueLost) {
            dieForGood(owner);
            return;
        }
        if (PENDING_MODEL.contains(owner.getUUID()) && owner.tickCount >= CPM_LOGIN_DELAY) {
            PENDING_MODEL.remove(owner.getUUID());
            CpmCompat.setHeartModel(owner);
        }
        if (now % MESSAGE_INTERVAL == 0) {
            SubterraneanHaunt.dropAggro(owner.serverLevel(), owner);
            owner.displayClientMessage(bodyDirections(owner, record), true);
        }
    }

    // A que distância o corpo ficou (ou em que dimensão)
    private static Component bodyDirections(ServerPlayer owner, Record record) {
        if (!owner.level().dimension().equals(record.statueDimension)) {
            return Component.literal("Seu corpo ficou em outra dimensão").withStyle(ChatFormatting.GRAY);
        }
        int distance = (int) Math.sqrt(owner.distanceToSqr(record.statuePosition));
        return Component.literal("Seu corpo está a " + distance + " blocos (botão direito nele para voltar)")
                .withStyle(ChatFormatting.GRAY);
    }

    // Os modificadores são temporários: no login o estado salvo em HeartRecords é refeito
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Record record = HeartRecords.get(player.server).get(player.getUUID());
        // O jogo fechou com ele pequeno e ele não está mais na forma de coração: o tamanho volta
        if (record == null || !record.heartForm) {
            resetHeartPym(player);
        }
        if (record == null) {
            return;
        }
        if (record.diesOnLogin) {
            dieForGood(player);
            return;
        }
        if (record.heartForm) {
            setState(player, HEART_FORM);
            applyHeartForm(player);
            PENDING_MODEL.add(player.getUUID());
            return;
        }
        boolean canBecomeHeart = player.server.overworld().getGameTime() - record.petrifiedAt >= BECOME_HEART_DELAY;
        player.setForcedPose(record.pose);
        setState(player, canBecomeHeart ? CAN_BECOME_HEART : PETRIFIED);
        applyFreeze(player, canBecomeHeart);
        if (record.revivesOnLogin) {
            heartReturned(player);
            return;
        }
        if (record.becomeHeartOnLogin) {
            record.becomeHeartOnLogin = false;
            becomeHeart(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING_MODEL.remove(event.getEntity().getUUID());
    }

    // ===== Modificadores (mesmo padrão da Assombração Subterrânea) =====

    private static void setState(ServerPlayer player, int state) {
        if (state == NORMAL) {
            removeModifier(player, PinoquioRegistry.CLOCKWORK_STATE, STATE_ID);
        } else {
            setModifier(player, PinoquioRegistry.CLOCKWORK_STATE, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
        }
    }

    private static double valueWithout(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        removeModifier(player, attribute, id);
        AttributeInstance instance = player.getAttribute(attribute);
        return instance == null ? 0 : instance.getValue();
    }

    private static void setModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
