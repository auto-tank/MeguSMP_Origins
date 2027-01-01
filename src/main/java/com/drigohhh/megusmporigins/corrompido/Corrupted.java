package com.drigohhh.megusmporigins.corrompido;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.anjo.Angels;
import com.drigohhh.megusmporigins.item.oath.DivineAppleItem;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
import com.drigohhh.megusmporigins.registry.itens.ItensRegistry;
import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// A raça dos Corrompidos: a terceira origem da camada escondida megusmp_origins:race (megusmp_origins:race_corrupted),
// dada pela staff com /neoorigins set <jogador> megusmp_origins:race megusmp_origins:race_corrupted. Como é a mesma
// camada dos Anjos, ninguém é Anjo e Corrompido ao mesmo tempo. Cada um continua com a origin que já tinha.
//
// A Barra de Corrupção (atributo megusmp_origins:corruption: os segundos jogados desde o último cristal; desenhada em
// CorruptionBarHud). Só corre online, fora do criativo e do espectador, e passa para o corpo novo ao morrer:
// - 3h: a barra zera. Aviso na tela e o 1º degrau: Fome I, Fraqueza I, Lentidão I, Fadiga de Mineração I, sussurros
//   quase inaudíveis e um embaçado leve nas bordas da tela (CorruptedClient);
// - 3h30: o 2º degrau (injogável, mas não mata): Cegueira, Lentidão IV, Fraqueza III, Fadiga de Mineração III, Fome II,
//   sussurros altos com batimento e o embaçado forte. Sem Náusea em nenhum degrau.
// Os efeitos são renovados a cada segundo (leite não resolve) e saem ao comer.
//
// O Cristal de Ygvar é a comida deles (só deles: YgvarCrystalItem). Comer enche a barra de novo:
// - restando 30min ou menos para o aviso (ou depois dele): come direto;
// - restando mais: a primeira tentativa só mostra o alerta; comer de novo (entre 1s e 5s depois) confirma e dá o buff
//   proporcional: Força, Velocidade e Regeneração, de nível I por 30s (restando ~31min) a nível II por 4min (restando
//   2h30 ou mais).
//
// Os cristais fazem parte do corpo:
// - ficam no inventário normal (o espaço do cristal fica preto e trancado; o que estava nele vai para o inventário,
//   ver YgvarSlot.canHoldLoose);
// - não dá para soltar (Q, arrastar para fora da tela): voltam para o inventário (no criativo pode);
// - na morte não caem (nem vão para o corpo do Corpse): voltam no corpo novo. Com o inventário cheio, os que não
//   couberem esperam (PENDING_CRYSTALS) e entram assim que houver espaço;
// - baú, shulker e afins já recusam o cristal para todos (YgvarRestriction).
//
// Anjos (as duas raças) e o Pinóquio (base e Evoluído) a 16 blocos de um Corrompido recebem Corrupção (CorruptionEffect)
// por 10s, renovada a cada segundo, num nível que sobe quanto mais perto do Corrompido mais próximo (I de 10 a 16
// blocos, II de 5 a 10, III a menos de 5; fora do raio, o resto dos 10s fica no I). No II e no III ela também tira meio
// coração a cada 5s/3s, sem matar. Os Deuses rejeitam os Corrompidos: a Maçã Divina é recusada. O nome deles fica com a cor #6e318f no chat, no
// Tab e acima da cabeça. Perder a raça por mais de 5s zera a barra (volta cheia se for Corrompido de novo).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Corrupted {
    public static final int NAME_COLOR = 0x6E318F;
    // Cor das mensagens na tela: o roxo do nome é escuro demais para ler sobre o jogo
    private static final int MESSAGE_COLOR = 0xA070D0;
    private static final int UPDATE_TICKS = 20;
    private static final int LOST_RACE_TICKS = 5 * 20;
    // A confirmação de comer cedo: vale de 1s a 5s depois do alerta (segurar o botão repete o uso a cada 4 ticks; com
    // o mínimo de 1s, segurar sem querer não confirma na hora)
    private static final int CONFIRM_MIN_TICKS = 20;
    private static final int CONFIRM_MAX_TICKS = 100;
    // Os efeitos dos degraus: renovados a cada segundo, com folga
    private static final int OWN_EFFECT_TICKS = 40;
    // Corrupção nos Anjos: o raio de cada nível (ao quadrado), quanto dura e o dano dos níveis II e III
    private static final double ANGEL_RADIUS_SQR = 16.0 * 16.0;
    private static final double LEVEL_TWO_RADIUS_SQR = 10.0 * 10.0;
    private static final double LEVEL_THREE_RADIUS_SQR = 5.0 * 5.0;
    private static final int CORRUPTION_TICKS = 10 * 20;
    private static final int LEVEL_TWO_HURT_TICKS = 5 * 20;
    private static final int LEVEL_THREE_HURT_TICKS = 3 * 20;
    private static final float CORRUPTION_HURT = 1.0f;
    // A Corrupção não mata: para com 1 coração
    private static final float CORRUPTION_MIN_HEALTH = 2.0f;
    // O buff de comer cedo
    private static final int BUFF_MIN_TICKS = 30 * 20;
    private static final int BUFF_MAX_TICKS = 4 * 60 * 20;
    private static final int THIRTY_MINUTES = 30 * 60;

    // Os efeitos de cada degrau (efeito, nível); os do 2º substituem os do 1º
    private record Own(Holder<MobEffect> effect, int amplifier) {}

    private static final Own[] STAGE_ONE = {
            new Own(MobEffects.HUNGER, 0),
            new Own(MobEffects.WEAKNESS, 0),
            new Own(MobEffects.MOVEMENT_SLOWDOWN, 0),
            new Own(MobEffects.DIG_SLOWDOWN, 0)
    };
    private static final Own[] STAGE_TWO = {
            new Own(MobEffects.BLINDNESS, 0),
            new Own(MobEffects.MOVEMENT_SLOWDOWN, 3),
            new Own(MobEffects.WEAKNESS, 2),
            new Own(MobEffects.DIG_SLOWDOWN, 2),
            new Own(MobEffects.HUNGER, 1)
    };

    // Só no servidor: o degrau de cada um no último segundo, o próximo sussurro (em segundos jogados), há quantos
    // ticks está sem a raça e se o nome foi pintado como Corrompido
    private static final Map<UUID, Integer> STAGE = new HashMap<>();
    private static final Map<UUID, Long> NEXT_WHISPER = new HashMap<>();
    private static final Map<UUID, Integer> NO_RACE_TICKS = new HashMap<>();
    private static final Map<UUID, Boolean> PAINTED = new HashMap<>();
    // O alerta de comer cedo (gameTime), um mapa para cada lado: o cliente decide sozinho se começa a comer
    private static final Map<UUID, Long> WARNED_SERVER = new HashMap<>();
    private static final Map<UUID, Long> WARNED_CLIENT = new HashMap<>();
    // O próximo dano da Corrupção de cada Anjo/Pinóquio (gameTime)
    private static final Map<UUID, Long> NEXT_CORRUPTION_HURT = new HashMap<>();

    private Corrupted() {}

    // ===== API (vale nos dois lados: os atributos são sincronizados) =====

    public static boolean isCorrupted(Player player) {
        return player.getAttributes().hasAttribute(CorrompidoRegistry.CORRUPTED)
                && player.getAttributeValue(CorrompidoRegistry.CORRUPTED) > 0.5;
    }

    // Segundos jogados desde o último cristal
    public static double elapsed(Player player) {
        return player.getAttributes().hasAttribute(CorrompidoRegistry.CORRUPTION)
                ? player.getAttributeBaseValue(CorrompidoRegistry.CORRUPTION) : 0.0;
    }

    // 0: estável; 1: depois do aviso (3h); 2: injogável (3h30)
    public static int stage(double elapsed) {
        return elapsed >= CorrompidoRegistry.FINAL_SECONDS ? 2 : elapsed >= CorrompidoRegistry.WARNING_SECONDS ? 1 : 0;
    }

    // Quanto o corpo já foi tomado, de 0 (acabou de comer) a 1 (injogável): o visual cresce com isso
    public static float corruption(Player player) {
        return (float) Mth.clamp(elapsed(player) / CorrompidoRegistry.FINAL_SECONDS, 0.0, 1.0);
    }

    // Para o comando de teste (CorruptionCommand): quantos minutos faltam para o aviso, de 180 (cheia) a -30 (o degrau
    // injogável). Os degraus e os avisos acompanham no próximo segundo
    public static void setRemainingMinutes(ServerPlayer player, int minutes) {
        setElapsed(player, CorrompidoRegistry.WARNING_SECONDS - minutes * 60.0);
    }

    private static void setElapsed(Player player, double seconds) {
        AttributeInstance instance = player.getAttribute(CorrompidoRegistry.CORRUPTION);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(seconds, 0.0, CorrompidoRegistry.FINAL_SECONDS));
        }
    }

    // ===== A barra =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        boolean corrupted = isCorrupted(player);
        paintName(player, corrupted);
        if (!corrupted) {
            countLostRace(player);
        }
        if (player.tickCount % UPDATE_TICKS != 0) {
            return;
        }
        returnPending(player);
        if (!corrupted) {
            if (STAGE.remove(id) != null) {
                clearOwnEffects(player);
            }
            corruptAngel(player);
            return;
        }
        NO_RACE_TICKS.remove(id);

        if (!player.isCreative() && !player.isSpectator() && player.isAlive()) {
            setElapsed(player, elapsed(player) + 1.0);
        }
        int stage = stage(elapsed(player));
        Integer before = STAGE.put(id, stage);
        if (before == null || before < stage) {
            if (stage == 1) {
                showOnScreen(player, "message.megusmp_origins.corrupted.warning");
            } else if (stage == 2) {
                showOnScreen(player, "message.megusmp_origins.corrupted.final");
            }
        }
        // Voltou de degrau (comeu, ou a barra foi mudada por comando): os efeitos do degrau antigo saem na hora
        if (before != null && before > stage) {
            clearOwnEffects(player);
            NEXT_WHISPER.remove(id);
        }
        if (stage > 0 && player.isAlive()) {
            for (Own own : stage == 2 ? STAGE_TWO : STAGE_ONE) {
                player.addEffect(new MobEffectInstance(own.effect(), OWN_EFFECT_TICKS, own.amplifier(), false, false, true));
            }
            whisper(player, stage);
        }
    }

    // Perdeu a raça: depois de 5s seguidos (a folga cobre o login, antes de o NeoOrigins aplicar o atributo) a barra
    // volta a ficar cheia
    private static void countLostRace(ServerPlayer player) {
        if (elapsed(player) <= 0.0) {
            NO_RACE_TICKS.remove(player.getUUID());
            return;
        }
        if (NO_RACE_TICKS.merge(player.getUUID(), 1, Integer::sum) >= LOST_RACE_TICKS) {
            NO_RACE_TICKS.remove(player.getUUID());
            setElapsed(player, 0.0);
        }
    }

    // O aviso: curto no meio da tela (só o subtítulo, que não quebra linha: <key>.short) e inteiro no chat, para não
    // passar despercebido
    private static void showOnScreen(ServerPlayer player, String key) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(20, 80, 30));
        player.connection.send(new ClientboundSetSubtitleTextPacket(
                Component.translatable(key + ".short").withColor(MESSAGE_COLOR)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.empty()));
        player.sendSystemMessage(Component.translatable(key).withColor(MESSAGE_COLOR)
                .withStyle(style -> style.withItalic(true)));
    }

    // Sussurros só para ele: baixos no 1º degrau (a cada 15 a 30s); altos e com o batimento do Warden no 2º
    private static void whisper(ServerPlayer player, int stage) {
        long now = (long) elapsed(player);
        long next = NEXT_WHISPER.getOrDefault(player.getUUID(), 0L);
        if (stage == 2 && now % 3 == 0) {
            player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.6f, 0.8f);
        }
        if (now < next) {
            return;
        }
        var random = player.getRandom();
        if (stage == 1) {
            // O som do Vale das Almas já é baixo por si: 0.6 fica audível, mas ainda bem discreto
            player.playNotifySound(SoundEvents.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value(), SoundSource.PLAYERS, 0.6f,
                    0.6f + random.nextFloat() * 0.2f);
            NEXT_WHISPER.put(player.getUUID(), now + 15 + random.nextInt(16));
        } else {
            player.playNotifySound(SoundEvents.AMBIENT_CAVE.value(), SoundSource.PLAYERS, 0.7f, 0.5f + random.nextFloat() * 0.2f);
            player.playNotifySound(SoundEvents.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value(), SoundSource.PLAYERS, 0.6f,
                    0.5f + random.nextFloat() * 0.3f);
            NEXT_WHISPER.put(player.getUUID(), now + 6 + random.nextInt(7));
        }
    }

    // Só tira o efeito se for o de um degrau (mesmo nível e curto): uma poção ou efeito de outra fonte fica
    private static void clearOwnEffects(ServerPlayer player) {
        for (Own[] stage : new Own[][]{STAGE_ONE, STAGE_TWO}) {
            for (Own own : stage) {
                MobEffectInstance current = player.getEffect(own.effect());
                if (current != null && current.getAmplifier() == own.amplifier()
                        && current.getDuration() <= OWN_EFFECT_TICKS) {
                    player.removeEffect(own.effect());
                }
            }
        }
    }

    // ===== Comer o cristal (chamado pelo YgvarCrystalItem, nos dois lados) =====

    // Se pode começar a comer agora. Com mais de 30min restando, a primeira tentativa só alerta (o aviso, do servidor)
    // e a seguinte, de 1s a 5s depois, confirma
    public static boolean canStartEating(Player player) {
        if (elapsed(player) >= CorrompidoRegistry.EARLY_LIMIT_SECONDS) {
            return true;
        }
        Map<UUID, Long> warned = player.level().isClientSide ? WARNED_CLIENT : WARNED_SERVER;
        long now = player.level().getGameTime();
        Long at = warned.get(player.getUUID());
        if (at != null && now - at >= 0 && now - at <= CONFIRM_MAX_TICKS) {
            if (now - at < CONFIRM_MIN_TICKS) {
                return false;
            }
            warned.remove(player.getUUID());
            return true;
        }
        warned.put(player.getUUID(), now);
        if (player instanceof ServerPlayer) {
            // O alerta inteiro no chat (a actionbar não quebra linha) e só o pedido de confirmação na actionbar
            player.sendSystemMessage(Component.translatable("message.megusmp_origins.corrupted.early")
                    .withColor(MESSAGE_COLOR).withStyle(style -> style.withItalic(true)));
            player.displayClientMessage(Component.translatable("message.megusmp_origins.corrupted.early.short")
                    .withColor(MESSAGE_COLOR), true);
        }
        return false;
    }

    // Terminou de comer (só no servidor): a barra enche de novo, os degraus saem e, se comeu cedo, o buff proporcional
    public static void eat(ServerPlayer player) {
        double remaining = CorrompidoRegistry.WARNING_SECONDS - elapsed(player);
        if (remaining > THIRTY_MINUTES) {
            double span = CorrompidoRegistry.WARNING_SECONDS - THIRTY_MINUTES - THIRTY_MINUTES;
            float strength = (float) Mth.clamp((remaining - THIRTY_MINUTES) / span, 0.0, 1.0);
            int ticks = Mth.lerpInt(strength, BUFF_MIN_TICKS, BUFF_MAX_TICKS);
            int amplifier = strength >= 0.5f ? 1 : 0;
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, amplifier));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, amplifier));
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, ticks, amplifier));
        }
        setElapsed(player, 0.0);
        clearOwnEffects(player);
        STAGE.put(player.getUUID(), 0);
        NEXT_WHISPER.remove(player.getUUID());
        WARNED_SERVER.remove(player.getUUID());

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK,
                SoundSource.PLAYERS, 1.0f, 0.6f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.2f, 0.5f);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + player.getBbHeight() * 0.6,
                player.getZ(), 40, 0.35, 0.5, 0.35, 0.05);
        player.displayClientMessage(Component.translatable("message.megusmp_origins.corrupted.ate")
                .withColor(MESSAGE_COLOR), true);
    }

    // ===== Os cristais do corpo =====

    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !isCorrupted(player) || player.isCreative()) {
            return;
        }
        ItemStack stack = event.getEntity().getItem();
        if (!stack.is(ItensRegistry.YGVAR_CRYSTAL.get())) {
            return;
        }
        event.setCanceled(true);
        giveBack(player, stack.getCount());
        player.displayClientMessage(Component.translatable("message.megusmp_origins.corrupted.cant_drop")
                .withColor(MESSAGE_COLOR), true);
    }

    // Depois do YgvarSlot (HIGH, que já esvaziou o espaço) e antes do Corpse (LOWEST): os cristais saem dos drops e
    // esperam o corpo novo. Com keepInventory, ficam no inventário
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isCorrupted(player)
                || player.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
        int kept = 0;
        Iterator<ItemEntity> drops = event.getDrops().iterator();
        while (drops.hasNext()) {
            ItemStack stack = drops.next().getItem();
            if (stack.is(ItensRegistry.YGVAR_CRYSTAL.get())) {
                kept += stack.getCount();
                drops.remove();
            }
        }
        if (kept > 0) {
            player.setData(CorrompidoRegistry.PENDING_CRYSTALS, player.getData(CorrompidoRegistry.PENDING_CRYSTALS) + kept);
        }
    }

    // De volta ao inventário; o que não couber espera espaço (também usado pelo YgvarSlot, ao esvaziar o espaço trancado)
    public static void giveBack(ServerPlayer player, int amount) {
        YgvarRestriction.allowArrivals(player);
        ItemStack stack = new ItemStack(ItensRegistry.YGVAR_CRYSTAL.get(), amount);
        player.getInventory().add(stack);
        if (!stack.isEmpty()) {
            player.setData(CorrompidoRegistry.PENDING_CRYSTALS,
                    player.getData(CorrompidoRegistry.PENDING_CRYSTALS) + stack.getCount());
        }
        player.containerMenu.broadcastChanges();
    }

    // Os que esperam entram assim que houver espaço (vivo)
    private static void returnPending(ServerPlayer player) {
        int pending = player.getData(CorrompidoRegistry.PENDING_CRYSTALS);
        if (pending <= 0 || !player.isAlive()) {
            return;
        }
        YgvarRestriction.allowArrivals(player);
        ItemStack stack = new ItemStack(ItensRegistry.YGVAR_CRYSTAL.get(), pending);
        player.getInventory().add(stack);
        if (stack.getCount() != pending) {
            player.setData(CorrompidoRegistry.PENDING_CRYSTALS, stack.getCount());
            player.containerMenu.broadcastChanges();
        }
    }

    // ===== Corrupção nos Anjos =====

    // A cada segundo, no Anjo/Pinóquio: o nível vem do Corrompido mais perto (vivo e fora do espectador)
    private static void corruptAngel(ServerPlayer player) {
        UUID id = player.getUUID();
        if (!(Angels.isAngel(player) || ClockworkBody.isClockwork(player)) || player.isSpectator() || player.isCreative()
                || !player.isAlive()) {
            NEXT_CORRUPTION_HURT.remove(id);
            return;
        }
        double nearest = Double.MAX_VALUE;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && other.isAlive() && !other.isSpectator() && isCorrupted(other)) {
                nearest = Math.min(nearest, other.distanceToSqr(player));
            }
        }
        int level = nearest <= LEVEL_THREE_RADIUS_SQR ? 2 : nearest <= LEVEL_TWO_RADIUS_SQR ? 1
                : nearest <= ANGEL_RADIUS_SQR ? 0 : -1;
        MobEffectInstance current = player.getEffect(CorrompidoRegistry.CORRUPTION_EFFECT);
        if (level < 0) {
            // Saiu do raio: o resto dos 10s fica no nível I, sem dano
            NEXT_CORRUPTION_HURT.remove(id);
            if (current != null && current.getAmplifier() > 0) {
                int left = current.getDuration();
                player.removeEffect(CorrompidoRegistry.CORRUPTION_EFFECT);
                player.addEffect(new MobEffectInstance(CorrompidoRegistry.CORRUPTION_EFFECT, left, 0, false, false, true));
            }
            return;
        }
        // Chegando mais perto, o nível novo substitui o antigo sozinho; se afastando, o antigo sai antes
        if (current != null && current.getAmplifier() > level) {
            player.removeEffect(CorrompidoRegistry.CORRUPTION_EFFECT);
        }
        player.addEffect(new MobEffectInstance(CorrompidoRegistry.CORRUPTION_EFFECT, CORRUPTION_TICKS, level, false, false, true));
        hurtByCorruption(player, level);
    }

    // Meio coração a cada 5s (II) ou 3s (III), o primeiro um intervalo depois de chegar ao nível
    private static void hurtByCorruption(ServerPlayer player, int level) {
        UUID id = player.getUUID();
        if (level < 1) {
            NEXT_CORRUPTION_HURT.remove(id);
            return;
        }
        long now = player.level().getGameTime();
        long interval = level >= 2 ? LEVEL_THREE_HURT_TICKS : LEVEL_TWO_HURT_TICKS;
        Long next = NEXT_CORRUPTION_HURT.get(id);
        if (next == null || next > now + interval) {
            NEXT_CORRUPTION_HURT.put(id, now + interval);
            return;
        }
        if (now < next) {
            return;
        }
        NEXT_CORRUPTION_HURT.put(id, now + interval);
        float amount = Math.min(CORRUPTION_HURT, player.getHealth() - CORRUPTION_MIN_HEALTH);
        if (amount > 0.0f) {
            player.hurt(new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(CorrompidoRegistry.CORRUPTION_DAMAGE)), amount);
        }
    }

    // Nem com outro mod aumentando o dano ela mata: o que passaria de 1 coração restante é cortado
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void capCorruptionDamage(LivingDamageEvent.Pre event) {
        if (event.getSource().is(CorrompidoRegistry.CORRUPTION_DAMAGE)) {
            float allowed = Math.max(0.0f, event.getEntity().getHealth() - CORRUPTION_MIN_HEALTH);
            if (event.getNewDamage() > allowed) {
                event.setNewDamage(allowed);
            }
        }
    }

    // Com Corrupção, a regeneração natural (curas de até meio coração, sem o efeito Regeneração) não acontece. Poções,
    // Regeneração e curas maiores continuam
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        if (event.getAmount() <= 1.0f && event.getEntity().hasEffect(CorrompidoRegistry.CORRUPTION_EFFECT)
                && !event.getEntity().hasEffect(MobEffects.REGENERATION)) {
            event.setCanceled(true);
        }
    }

    // ===== Os Deuses rejeitam os Corrompidos =====

    // Nos dois lados (o atributo é sincronizado), o aviso só do servidor
    @SubscribeEvent
    public static void onStartEating(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player && event.getItem().getItem() instanceof DivineAppleItem
                && isCorrupted(player)) {
            event.setCanceled(true);
            if (player instanceof ServerPlayer) {
                player.displayClientMessage(Component.translatable("message.megusmp_origins.corrupted.gods_reject")
                        .withColor(MESSAGE_COLOR), true);
            }
        }
    }

    // ===== A cor do nome =====

    // Vale nos dois lados: o nome no chat e acima da cabeça. Por último, como a cor dos juramentos (Oaths)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onNameFormat(PlayerEvent.NameFormat event) {
        if (isCorrupted(event.getEntity())) {
            event.setDisplayname(event.getDisplayname().copy().withColor(NAME_COLOR));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTabListNameFormat(PlayerEvent.TabListNameFormat event) {
        Player player = event.getEntity();
        if (isCorrupted(player)) {
            Component name = event.getDisplayName() != null ? event.getDisplayName() : player.getDisplayName();
            event.setDisplayName(name.copy().withColor(NAME_COLOR));
        }
    }

    // O nome é guardado depois de montado: quando a raça chega ou sai, monta de novo
    private static void paintName(ServerPlayer player, boolean corrupted) {
        if (player.tickCount % UPDATE_TICKS != 0) {
            return;
        }
        Boolean painted = PAINTED.put(player.getUUID(), corrupted);
        if (painted == null ? corrupted : painted != corrupted) {
            player.refreshDisplayName();
            player.refreshTabListName();
        }
    }

    // ===== Morte, entrada e saída =====

    // A barra passa para o corpo novo (os atributos não passam sozinhos); os degraus voltam no próximo segundo
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        setElapsed(event.getEntity(), elapsed(event.getOriginal()));
        STAGE.remove(event.getEntity().getUUID());
        NEXT_CORRUPTION_HURT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        PAINTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        STAGE.remove(id);
        NEXT_WHISPER.remove(id);
        NO_RACE_TICKS.remove(id);
        PAINTED.remove(id);
        WARNED_SERVER.remove(id);
        NEXT_CORRUPTION_HURT.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STAGE.clear();
        NEXT_WHISPER.clear();
        NO_RACE_TICKS.clear();
        PAINTED.clear();
        WARNED_SERVER.clear();
        WARNED_CLIENT.clear();
        NEXT_CORRUPTION_HURT.clear();
    }
}
