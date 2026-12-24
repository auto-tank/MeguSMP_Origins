package com.drigohhh.megusmporigins.ygvar;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

// O registro de cada remoção de Cristal de Ygvar: no log do servidor e numa linha (com data e hora) em
// logs/ygvar-removidos.log, que é a base para o admin devolver os cristais com /give
final class YgvarLog {
    private static final String FILE = "ygvar-removidos.log";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private YgvarLog() {}

    static void record(ServerPlayer player, int count, String origin) {
        BlockPos pos = player.blockPosition();
        String line = String.format("[YgvarCrystal] removidos %d | jogador=%s (%s) | origem=%s | %s %d %d %d", count,
                player.getGameProfile().getName(), player.getUUID(), origin, player.level().dimension().location(),
                pos.getX(), pos.getY(), pos.getZ());
        MeguSMPOrigins.LOGGER.info(line);
        append("[" + LocalDateTime.now().format(TIME) + "] " + line + System.lineSeparator());
    }

    // A pasta é criada de novo a cada escrita: já apagaram a pasta logs com o servidor ligado
    private static synchronized void append(String text) {
        Path dir = FMLPaths.GAMEDIR.get().resolve("logs");
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(FILE), text, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            MeguSMPOrigins.LOGGER.error("[YgvarCrystal] não deu para escrever em logs/{}", FILE, e);
        }
    }
}
