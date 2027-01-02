package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

// As formas da Minhoca Cósmica, na ordem da roda do Adaptar... A ordem é salva com o jogador e vai no atributo worm_form:
// forma nova entra no fim.
public enum WormForm {
    COSMIC("cosmica", 0xB678FF),
    AQUATIC("aquatica", 0x35D0C4),
    DESERT("deserta", 0xE6BC63),
    INFERNAL("infernal", 0xF0563A),
    SPATIAL("espacial", 0x8C8CFF);

    public final String id;
    public final int color;

    WormForm(String id, int color) {
        this.id = id;
        this.color = color;
    }

    public MutableComponent displayName() {
        return Component.translatable("worm_form.megusmp_origins." + this.id);
    }

    // O ícone da roda (32x32)
    public ResourceLocation icon() {
        return MeguSMPOrigins.id("textures/gui/minhoca_cosmica/" + this.id + ".png");
    }

    public static WormForm byIndex(int index) {
        WormForm[] values = values();
        return index >= 0 && index < values.length ? values[index] : COSMIC;
    }
}
