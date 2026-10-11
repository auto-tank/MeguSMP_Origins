package com.drigohhh.drismp;

import com.drigohhh.drismp.admin.TabHide;
import com.drigohhh.drismp.registry.tests.TestEntities;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(DriSMP.MODID)
public class DriSMP {
    public static final String MODID = "drismp";
    public static final Logger LOGGER = LogUtils.getLogger();

    public DriSMP(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("[DriSMP] Inicializando registros modulares...");

        // === MÓDULO: SKILLS DE TESTE ===
        TestEntities.register(modEventBus);

        // === MÓDULO: ADMIN ===
        TabHide.register();

        // === FUTUROS MÓDULOS DE CLASSES / JOGADORES ===
        // PaladinSounds.register(modEventBus);
        // PaladinEntities.register(modEventBus);
    }
}