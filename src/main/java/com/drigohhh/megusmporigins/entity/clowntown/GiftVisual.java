package com.drigohhh.megusmporigins.entity.clowntown;

// O que o GiftRenderer precisa saber dos presentes do Delusion's Gift para desenhá-los (só no cliente)
public interface GiftVisual {
    // Baú duplo (o presente grande) ou simples (os pequenos)
    boolean isDouble();

    // Quanto a tampa está aberta, de 0 (fechada) a 1 (aberta)
    float lidOpenness(float partialTick);

    // O quanto ele está sacudindo, de 0 (parado) a 1
    float shake(float partialTick);
}
