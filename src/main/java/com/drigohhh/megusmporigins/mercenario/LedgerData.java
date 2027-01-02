package com.drigohhh.megusmporigins.mercenario;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// O que o Livro de Contas do Mercenário guarda (o attachment MercenarioRegistry.LEDGER; a regra fica em Ledger). Os
// tempos são ticks jogados, e não o relógio do mundo: param com ele offline, e não ficam presos se o relógio voltar.
public final class LedgerData {
    // Um aliado que pagou uma cobrança (o nome fica guardado para o livro mostrar mesmo com ele offline)
    public record Signer(UUID id, String name) {
        static final Codec<Signer> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Signer::id),
                Codec.STRING.fieldOf("name").forGetter(Signer::name)
        ).apply(i, Signer::new));
    }

    // Uma vida já cobrada: não vale de novo até `until` (em ticks jogados, o `played`)
    public record Victim(UUID id, String name, long until) {
        static final Codec<Victim> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Victim::id),
                Codec.STRING.fieldOf("name").forGetter(Victim::name),
                Codec.LONG.fieldOf("until").forGetter(Victim::until)
        ).apply(i, Victim::new));
    }

    public static final Codec<LedgerData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("mode", Ledger.PACIFIC).forGetter(d -> d.mode),
            Codec.INT.optionalFieldOf("cycle", 0).forGetter(d -> d.cycle),
            Codec.INT.optionalFieldOf("kills", 0).forGetter(d -> d.kills),
            Codec.LONG.optionalFieldOf("played", 0L).forGetter(d -> d.played),
            Signer.CODEC.optionalFieldOf("signer").forGetter(d -> Optional.ofNullable(d.signer)),
            Victim.CODEC.listOf().optionalFieldOf("victims", List.of()).forGetter(d -> d.victims)
    ).apply(i, LedgerData::new));

    // Ledger.PACIFIC, NEUTRAL ou AGGRESSIVE
    int mode;
    // Ticks jogados desde o último pagamento: a cobrança abre ao chegar no intervalo do modo
    int cycle;
    // Abates de mobs hostis desde que a cobrança abriu
    int kills;
    // Ticks jogados no total, sem zerar (as travas das vidas cobradas contam por ele)
    long played;
    // Quem pagou a última cobrança; null = ele mesmo (ou ninguém ainda)
    @Nullable
    Signer signer;
    final List<Victim> victims = new ArrayList<>();

    public LedgerData() {
        this.mode = Ledger.PACIFIC;
    }

    private LedgerData(int mode, int cycle, int kills, long played, Optional<Signer> signer, List<Victim> victims) {
        this.mode = Math.clamp(mode, Ledger.PACIFIC, Ledger.AGGRESSIVE);
        this.cycle = Math.max(0, cycle);
        this.kills = Math.max(0, kills);
        this.played = Math.max(0L, played);
        this.signer = signer.orElse(null);
        this.victims.addAll(victims);
    }
}
