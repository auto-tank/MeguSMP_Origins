package com.drigohhh.megusmporigins.skillclock;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkillClockPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

// Relógios das skills com tempo (a Burning Requiem do Chooser, as duas skills da Réplica de Ícarus): um anel acima da
// barra de fome com o ícone da skill no meio (client/SkillClockHud). Cada relógio passa por até três fases seguidas,
// cada uma com a sua cor, e some quando a última zera:
// - ACTIVE: o tempo da skill ligada;
// - PRICE: o tempo do preço depois dela (os debuffs);
// - COOLDOWN: o que falta da recarga, contada a partir do uso. Quando ele zera a skill pode ser usada de novo.
// A recarga dessas skills é do MeguSMP Origins, e não do NeoOrigins (cooldown_ticks 0 no JSON), para o ícone de recarga dele não
// aparecer no meio da tela: cada skill guarda o próprio uso (salvo com o jogador) e recusa o uso antes da hora
// (refuseIfCooling). O servidor só avisa o cliente quando a fase de um relógio muda (sync); o cliente calcula o que
// falta pelo próprio gameTime, que anda junto com o do servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SkillClocks {
    public static final byte NONE = 0;
    public static final byte ACTIVE = 1;
    public static final byte PRICE = 2;
    public static final byte COOLDOWN = 3;

    // Só no servidor: a fase e o fim de cada relógio que cada jogador já recebeu
    private static final Map<UUID, Map<SkillClock, long[]>> SENT = new HashMap<>();
    // Contagem de apertos de tecla de habilidade no último uso de cada skill (ver SkillKeyPayload): sem recarga no
    // NeoOrigins, segurar a tecla repetiria o comando
    private static final Map<UUID, Map<SkillClock, Integer>> LAST_PRESS = new HashMap<>();

    private SkillClocks() {}

    // ===== Servidor =====

    // Um aperto novo da tecla (e não a repetição de quem a segura)
    public static boolean freshPress(ServerPlayer player, SkillClock clock) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.computeIfAbsent(player.getUUID(), id -> new EnumMap<>(SkillClock.class)).put(clock, presses);
        return last == null || presses > last;
    }

    // Ainda em recarga (used = gameTime do último uso, 0 = nunca usada): avisa quanto falta e devolve true
    public static boolean refuseIfCooling(ServerPlayer player, long used, int cooldownTicks, String skillName) {
        long left = used == 0L ? 0L : used + cooldownTicks - player.level().getGameTime();
        if (left <= 0) {
            return false;
        }
        long seconds = (left + 19) / 20;
        player.displayClientMessage(Component.literal(String.format("%s em recarga: %d:%02d", skillName,
                seconds / 60, seconds % 60)).withStyle(ChatFormatting.GRAY), true);
        return true;
    }

    // Um gameTime salvo com o jogador (type) nunca fica mais que maxAhead ticks à frente de agora: maxAhead 0 para o
    // momento de um uso ou de um golpe, a duração inteira para o fim de algo. O relógio do mundo pode voltar (o servidor
    // caiu antes de salvar o mundo, o mapa foi trocado mantendo os jogadores...) e aí o que foi guardado antes ficava "no
    // futuro": a recarga durava minutos ou horas e o que conta o tempo desde o uso parava (o mesmo problema que já houve
    // nas skills do Abysswalker). 0 = nada guardado, fica como está.
    public static void clampStoredTime(ServerPlayer player, Supplier<AttachmentType<Long>> type, long maxAhead) {
        long stored = player.getData(type);
        long limit = player.level().getGameTime() + maxAhead;
        if (stored != 0L && stored > limit) {
            player.setData(type, limit);
        }
    }

    // Manda ao cliente a fase atual do relógio, se mudou. show = false (não tem a origem) desliga o relógio.
    // - activeEnd: gameTime em que a skill ligada acaba (0 = desligada);
    // - priceEnd: gameTime em que o preço acaba (0 ou já passado = sem preço);
    // - cooldownEnd: gameTime em que a recarga acaba;
    // - cooldownPhaseTicks: a duração da fase de recarga de quem passou pela skill e pelo preço inteiros. O anel começa
    //   cheio com ela, ou com o que falta, se a fase começou antes (a skill foi interrompida).
    public static void sync(ServerPlayer player, SkillClock clock, boolean show, long activeEnd, int activeTicks,
                            long priceEnd, int priceTicks, long cooldownEnd, int cooldownPhaseTicks) {
        long now = player.level().getGameTime();
        byte phase = NONE;
        long end = 0L;
        int total = 0;
        if (show) {
            if (activeEnd > 0L) {
                phase = ACTIVE;
                end = activeEnd;
                total = activeTicks;
            } else if (priceEnd > now) {
                phase = PRICE;
                end = priceEnd;
                total = priceTicks;
            } else if (cooldownEnd > now) {
                phase = COOLDOWN;
                end = cooldownEnd;
                total = (int) Math.max(cooldownEnd - now, cooldownPhaseTicks);
            }
        }
        Map<SkillClock, long[]> sent = SENT.computeIfAbsent(player.getUUID(), id -> new EnumMap<>(SkillClock.class));
        long[] last = sent.get(clock);
        // O cliente começa sem relógio nenhum: NONE só precisa ir se algo já foi mandado
        if (last != null ? last[0] == phase && last[1] == end : phase == NONE) {
            return;
        }
        sent.put(clock, new long[]{phase, end});
        SkillClockPayload.send(player, clock, phase, end, total);
    }

    // Ao voltar, os relógios são mandados de novo
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
        LAST_PRESS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SENT.clear();
        LAST_PRESS.clear();
    }

    // ===== Cliente (sem nenhuma classe de cliente: o pacote chama set e o desenho fica em client/SkillClockHud) =====

    public record State(byte phase, long endGameTime, int totalTicks) {
        // De 0 a 1: quanto da fase atual ainda falta (0 = sem relógio)
        public float remaining(long gameTime, float partialTick) {
            if (phase == NONE || totalTicks <= 0) {
                return 0;
            }
            float left = endGameTime - gameTime - partialTick;
            return Math.clamp(left / totalTicks, 0, 1);
        }
    }

    private static final Map<SkillClock, State> CLIENT = new EnumMap<>(SkillClock.class);

    public static void set(SkillClock clock, byte phase, long endGameTime, int totalTicks) {
        if (phase == NONE) {
            CLIENT.remove(clock);
        } else {
            CLIENT.put(clock, new State(phase, endGameTime, totalTicks));
        }
    }

    public static Map<SkillClock, State> clientClocks() {
        return CLIENT;
    }

    public static void resetClient() {
        CLIENT.clear();
    }
}
