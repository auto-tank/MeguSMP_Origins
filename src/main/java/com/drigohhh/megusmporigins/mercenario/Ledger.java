package com.drigohhh.megusmporigins.mercenario;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.SoulMend;
import com.drigohhh.megusmporigins.network.LedgerMenuPayload;
import com.drigohhh.megusmporigins.registry.mercenario.MercenarioRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

// O Livro de Contas do Mercenário ("Uma vida foi poupada, agora cobre o preço"). Conta o tempo jogado (para com ele
// offline, continua depois da morte) e, a cada intervalo do modo, abre uma cobrança: abates de mobs hostis ou
// esmeraldas. Os abates só contam depois que ela abre.
// - Os modos: Pacífico (15 min, 10 abates ou 3 esmeraldas), Neutro (30 min, 50 ou 16) e Agressivo (60 min, 100 ou
//   32). Pagar com abates ou esmeraldas (as dele, pelo livro, ou as de um aliado) desce um modo; abater um jogador
//   quita tudo e sobe um. No Neutro e no Agressivo ele está procurado: brilha para todos 10s a cada 5 min e o Foco
//   causa +40% (em vez de +25%).
// - Abater um jogador: conta quando ele cai (PlayerRevive) ou morre pelo Mercenário (SoulMend.playerFell). A mesma vida
//   não vale de novo por 1 hora jogada, com um aviso dizendo quanto falta.
// - Um aliado paga agachado, com clique direito no Mercenário segurando esmeraldas (o preço do modo). O mesmo aliado
//   não paga duas cobranças seguidas. Até a próxima cobrança, a Resiliência recarrega em 30s perto dele.
// - Sem pagar, as penalidades vêm 10, 30, 60 e 90 min depois de a cobrança abrir: -15% de dano e sem a carga rápida do
//   Caçador; sem a resistência a repulsão e sem a cura por abate; -30%; -45%, sem Visão Noturna e sem a Resiliência.
//   Pagar tira todas e o tempo recomeça.
// A tecla do Livro abre o livro (LedgerMenuPayload → LedgerScreen), de onde ele paga com as próprias esmeraldas
// (LedgerPayPayload → payWithEmeralds). O relógio (SkillClock.MERC_LEDGER) mostra o tempo até a cobrança e, com ela
// aberta, até a próxima penalidade (cheio e vermelho na última).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Ledger {
    private static final int MINUTE = 60 * 20;

    public static final int PACIFIC = 0;
    public static final int NEUTRAL = 1;
    public static final int AGGRESSIVE = 2;
    public static final String[] MODE_NAMES = {"Pacífico", "Neutro", "Agressivo"};
    // A cada quanto tempo jogado vem a cobrança, e o preço dela, por modo
    public static final int[] INTERVAL_TICKS = {15 * MINUTE, 30 * MINUTE, 60 * MINUTE};
    public static final int[] KILLS = {10, 50, 100};
    public static final int[] EMERALDS = {3, 16, 32};

    // Quanto tempo depois de a cobrança abrir vem cada penalidade (os estágios 1 a 4)
    public static final int[] STAGE_TICKS = {10 * MINUTE, 30 * MINUTE, 60 * MINUTE, 90 * MINUTE};
    public static final int MAX_STAGE = 4;
    // O que cada estágio tira (Mercenary, Resilience)
    public static final int STAGE_NO_QUICK_DRAW = 1;
    public static final int STAGE_NO_KNOCKBACK = 2;
    public static final int STAGE_NO_KILL_HEAL = 2;
    // O dano que ele causa em cada estágio (0 a 4)
    private static final float[] DAMAGE_FACTOR = {1.0f, 0.85f, 0.85f, 0.70f, 0.55f};
    public static final String[] STAGE_TEXTS = {
            "-15% de dano e sem a carga rápida",
            "sem resistência a repulsão e sem a cura por abate",
            "-30% de dano",
            "-45% de dano, sem Visão Noturna e sem a Resiliência"};

    public static final long VICTIM_LOCK_TICKS = 60L * MINUTE;
    // Perto de quem pagou a última cobrança, a Resiliência recarrega mais rápido
    private static final double SIGNER_RANGE = 16.0;
    // Procurado (Neutro e Agressivo): brilha para todos GLOW_TICKS a cada GLOW_EVERY
    private static final int GLOW_EVERY = 5 * MINUTE;
    private static final int GLOW_TICKS = 10 * 20;
    // O fim do relógio na penalidade máxima: fixo, para ele ficar cheio sem ser reenviado
    private static final long FAR = Long.MAX_VALUE / 4;

    private Ledger() {}

    // ===== Estado =====

    static LedgerData data(Player player) {
        return player.getData(MercenarioRegistry.LEDGER);
    }

    public static boolean isOpen(int mode, int cycle) {
        return cycle >= INTERVAL_TICKS[mode];
    }

    // 0 sem penalidade (ou sem cobrança), até MAX_STAGE
    public static int stage(int mode, int cycle) {
        if (!isOpen(mode, cycle)) {
            return 0;
        }
        int over = cycle - INTERVAL_TICKS[mode];
        int stage = 0;
        while (stage < MAX_STAGE && over >= STAGE_TICKS[stage]) {
            stage++;
        }
        return stage;
    }

    private static boolean isOpen(LedgerData data) {
        return isOpen(data.mode, data.cycle);
    }

    private static int stage(LedgerData data) {
        return stage(data.mode, data.cycle);
    }

    public static int stage(ServerPlayer player) {
        return stage(data(player));
    }

    public static float damageFactor(ServerPlayer player) {
        return DAMAGE_FACTOR[stage(player)];
    }

    // Procurado: no Neutro ou no Agressivo
    public static boolean isWanted(ServerPlayer player) {
        return data(player).mode >= NEUTRAL;
    }

    // Perto (e no mesmo mundo) de quem pagou a última cobrança, enquanto a próxima não abre
    public static boolean signerNearby(ServerPlayer player) {
        LedgerData data = data(player);
        if (data.signer == null || isOpen(data)) {
            return false;
        }
        ServerPlayer ally = player.server.getPlayerList().getPlayer(data.signer.id());
        return ally != null && ally.isAlive() && ally.level() == player.level()
                && ally.distanceToSqr(player) <= SIGNER_RANGE * SIGNER_RANGE;
    }

    // ===== O tempo =====

    // Conta todo tick jogado, vivo ou não (assim o relógio não anda para trás na tela de morte)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Mercenary.isMercenary(player)) {
            return;
        }
        LedgerData data = data(player);
        boolean wasOpen = isOpen(data);
        int before = stage(data);
        data.cycle++;
        data.played++;
        if (!wasOpen && isOpen(data)) {
            openCharge(player, data);
        }
        int after = stage(data);
        if (after > before) {
            announceStage(player, after);
        }
        if (data.played % 20 == 0) {
            data.victims.removeIf(victim -> victim.until() <= data.played);
        }
        if (data.mode >= NEUTRAL && player.isAlive()) {
            int inBlock = data.cycle % GLOW_EVERY;
            // Reposto a cada segundo da janela: o leite não tira
            if (inBlock < GLOW_TICKS && inBlock % 20 == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS - inBlock, 0, false, false, true));
            }
        }
    }

    private static void openCharge(ServerPlayer player, LedgerData data) {
        data.kills = 0;
        player.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.8f, 0.5f);
        player.displayClientMessage(Component.literal("O Livro de Contas cobra o preço").withStyle(ChatFormatting.GOLD), true);
        player.sendSystemMessage(Component.literal("O Livro de Contas cobra: ").withStyle(ChatFormatting.GOLD)
                .append(price(data.mode).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(". Pague pela tecla do Livro ou com os abates. Sem pagar, a primeira penalidade "
                        + "vem em 10 min.").withStyle(ChatFormatting.GRAY)));
        sendUpdate(player);
    }

    private static void announceStage(ServerPlayer player, int stage) {
        player.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0f, 0.35f);
        player.displayClientMessage(Component.literal("A dívida pesa: penalidade " + stage)
                .withStyle(ChatFormatting.DARK_RED), true);
        player.sendSystemMessage(Component.literal("Livro de Contas, penalidade " + stage + ": ")
                .withStyle(ChatFormatting.DARK_RED)
                .append(Component.literal(STAGE_TEXTS[stage - 1] + ".").withStyle(ChatFormatting.RED)));
        sendUpdate(player);
    }

    private static MutableComponent price(int mode) {
        return Component.literal(KILLS[mode] + " abates de mobs hostis ou " + EMERALDS[mode] + " esmeraldas");
    }

    // ===== Pagamentos =====

    // Quitou: o modo novo, o tempo recomeça e as penalidades saem. signer: o aliado que pagou (null = ele mesmo)
    private static void settle(ServerPlayer player, LedgerData data, int mode, @Nullable LedgerData.Signer signer) {
        data.mode = mode;
        data.cycle = 0;
        data.kills = 0;
        data.signer = signer;
        Mercenary.updateQuickDraw(player);
        player.playNotifySound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 1.0f, 1.0f);
        player.sendSystemMessage(Component.literal("Modo " + MODE_NAMES[mode] + ": a próxima cobrança vem em "
                + INTERVAL_TICKS[mode] / MINUTE + " min (").withStyle(ChatFormatting.GRAY)
                .append(price(mode)).append(")."));
        sendUpdate(player);
    }

    private static void payDown(ServerPlayer player, LedgerData data, @Nullable LedgerData.Signer signer) {
        settle(player, data, Math.max(PACIFIC, data.mode - 1), signer);
    }

    // LOWEST e recebendo as mortes canceladas: o PlayerRevive cancela a de quem fica caído (ver SoulMend)
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || !Mercenary.isMercenary(killer)
                || killer.isDeadOrDying()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim == killer) {
            return;
        }
        // A cura da Resiliência depois do pagamento: o abate que quita a dívida já cura
        if (victim instanceof ServerPlayer target) {
            if (SoulMend.playerFell(target, event.getSource(), event.isCanceled())) {
                claimLife(killer, target);
                Resilience.onKill(killer);
            }
        } else if (victim instanceof Enemy && !event.isCanceled()) {
            countKill(killer);
            Resilience.onKill(killer);
        }
    }

    private static void countKill(ServerPlayer player) {
        LedgerData data = data(player);
        if (!isOpen(data)) {
            return;
        }
        data.kills++;
        if (data.kills >= KILLS[data.mode]) {
            player.sendSystemMessage(Component.literal("A cobrança foi paga com abates.").withStyle(ChatFormatting.GOLD));
            payDown(player, data, null);
        } else {
            player.displayClientMessage(Component.literal("Livro de Contas: " + data.kills + "/" + KILLS[data.mode])
                    .withStyle(ChatFormatting.GOLD), true);
            sendUpdate(player);
        }
    }

    private static void claimLife(ServerPlayer killer, ServerPlayer target) {
        LedgerData data = data(killer);
        for (LedgerData.Victim victim : data.victims) {
            if (victim.id().equals(target.getUUID()) && victim.until() > data.played) {
                long minutes = (victim.until() - data.played + MINUTE - 1) / MINUTE;
                killer.displayClientMessage(Component.literal("Essa vida já foi cobrada (" + minutes + " min)")
                        .withStyle(ChatFormatting.RED), true);
                killer.sendSystemMessage(Component.literal("O Livro de Contas já cobrou a vida de "
                        + target.getGameProfile().getName() + ": ela só vale de novo daqui a " + minutes
                        + " min de jogo. Nada foi pago.").withStyle(ChatFormatting.RED));
                return;
            }
        }
        data.victims.removeIf(victim -> victim.id().equals(target.getUUID()));
        data.victims.add(new LedgerData.Victim(target.getUUID(), target.getGameProfile().getName(),
                data.played + VICTIM_LOCK_TICKS));
        int mode = Math.min(AGGRESSIVE, data.mode + 1);
        killer.sendSystemMessage(Component.literal("A vida de " + target.getGameProfile().getName()
                + " quitou a dívida. Você está procurado: brilha para todos 10s a cada 5 min e o Foco causa +40%.")
                .withStyle(ChatFormatting.DARK_RED));
        target.sendSystemMessage(Component.literal("A sua vida pagou a dívida de " + killer.getGameProfile().getName()
                + ".").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        settle(killer, data, mode, null);
    }

    // Pelo livro (LedgerPayPayload): as esmeraldas dele
    public static void payWithEmeralds(ServerPlayer player) {
        if (!Mercenary.isMercenary(player) || player.isDeadOrDying()) {
            return;
        }
        LedgerData data = data(player);
        if (!isOpen(data)) {
            sendUpdate(player);
            return;
        }
        int price = EMERALDS[data.mode];
        if (emeralds(player) < price) {
            player.displayClientMessage(Component.literal("Faltam esmeraldas: custa " + price)
                    .withStyle(ChatFormatting.RED), true);
            sendUpdate(player);
            return;
        }
        takeEmeralds(player, price);
        player.sendSystemMessage(Component.literal("A cobrança foi paga com " + price + " esmeraldas.")
                .withStyle(ChatFormatting.GOLD));
        payDown(player, data, null);
    }

    // Um aliado agachado, com clique direito no Mercenário segurando esmeraldas. Nos dois lados, para o cliente não
    // tentar outra interação; o pagamento é só no servidor
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        Player payer = event.getEntity();
        if (!(event.getTarget() instanceof Player mercenary) || !payer.isShiftKeyDown()
                || !event.getItemStack().is(Items.EMERALD) || !Mercenary.isMercenary(mercenary)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (payer instanceof ServerPlayer ally && mercenary instanceof ServerPlayer target) {
            sign(ally, target);
        }
    }

    private static void sign(ServerPlayer ally, ServerPlayer mercenary) {
        LedgerData data = data(mercenary);
        String name = mercenary.getGameProfile().getName();
        if (!isOpen(data)) {
            ally.displayClientMessage(Component.literal("O livro de " + name + " não tem cobrança aberta")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (data.signer != null && data.signer.id().equals(ally.getUUID())) {
            ally.displayClientMessage(Component.literal("Você pagou a última: esta é de outro")
                    .withStyle(ChatFormatting.RED), true);
            ally.sendSystemMessage(Component.literal("Você pagou a última cobrança de " + name
                    + ": o mesmo jogador não paga duas seguidas.").withStyle(ChatFormatting.RED));
            return;
        }
        int price = EMERALDS[data.mode];
        if (emeralds(ally) < price) {
            ally.displayClientMessage(Component.literal("Faltam esmeraldas: custa " + price)
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        takeEmeralds(ally, price);
        String allyName = ally.getGameProfile().getName();
        ally.playNotifySound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 1.0f, 1.0f);
        ally.sendSystemMessage(Component.literal("Você assinou o Livro de Contas de " + name + " com " + price
                + " esmeraldas.").withStyle(ChatFormatting.GOLD));
        mercenary.sendSystemMessage(Component.literal(allyName + " pagou a sua cobrança com " + price
                + " esmeraldas. Até a próxima, a Resiliência recarrega em 30s perto dele.").withStyle(ChatFormatting.GOLD));
        payDown(mercenary, data, new LedgerData.Signer(ally.getUUID(), allyName));
    }

    private static int emeralds(Player player) {
        return player.getInventory().countItem(Items.EMERALD);
    }

    // O mesmo jeito do /clear
    private static void takeEmeralds(ServerPlayer player, int count) {
        player.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.EMERALD), count,
                player.inventoryMenu.getCraftSlots());
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.slotsChanged(player.getInventory());
    }

    // ===== O livro (a tecla 2) =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_merc_ledger")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    openBook(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void openBook(ServerPlayer player) {
        if (!Mercenary.isMercenary(player) || !SkillClocks.freshPress(player, SkillClock.MERC_LEDGER)) {
            return;
        }
        player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 1.0f);
        sendMenu(player, true);
    }

    // O livro aberto na tela se atualiza (o cliente ignora se ele estiver fechado)
    private static void sendUpdate(ServerPlayer player) {
        sendMenu(player, false);
    }

    private static void sendMenu(ServerPlayer player, boolean open) {
        LedgerData data = data(player);
        List<LedgerMenuPayload.Life> lives = new ArrayList<>();
        for (LedgerData.Victim victim : data.victims) {
            if (victim.until() > data.played) {
                lives.add(new LedgerMenuPayload.Life(victim.name(), (int) (victim.until() - data.played)));
            }
        }
        PacketDistributor.sendToPlayer(player, new LedgerMenuPayload(open, (byte) data.mode, data.cycle, data.kills,
                data.signer == null ? "" : data.signer.name(), lives));
    }

    public static void syncClock(ServerPlayer player) {
        if (!Mercenary.isMercenary(player)) {
            SkillClocks.sync(player, SkillClock.MERC_LEDGER, false, 0L, 0, 0L, 0, 0L, 0);
            return;
        }
        LedgerData data = data(player);
        long now = player.level().getGameTime();
        int interval = INTERVAL_TICKS[data.mode];
        if (data.cycle < interval) {
            SkillClocks.sync(player, SkillClock.MERC_LEDGER, true, 0L, 0, 0L, 0, now + interval - data.cycle, interval);
            return;
        }
        int stage = stage(data);
        if (stage >= MAX_STAGE) {
            SkillClocks.sync(player, SkillClock.MERC_LEDGER, true, 0L, 0, FAR, 1, 0L, 0);
            return;
        }
        int over = data.cycle - interval;
        int from = stage == 0 ? 0 : STAGE_TICKS[stage - 1];
        SkillClocks.sync(player, SkillClock.MERC_LEDGER, true, 0L, 0, now + STAGE_TICKS[stage] - over,
                STAGE_TICKS[stage] - from, 0L, 0);
    }
}
