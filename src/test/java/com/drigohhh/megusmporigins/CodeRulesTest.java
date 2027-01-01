package com.drigohhh.megusmporigins;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.drigohhh.megusmporigins.ProjectFiles.JAVA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// As regras do código que o compilador não cobra: esquecer uma delas compila, e o problema só aparece no jogo.
class CodeRulesTest {
    private static final Path PACKAGE = JAVA.resolve("com/drigohhh/megusmporigins");
    private static final Path STORED_TIMES = PACKAGE.resolve("skillclock/StoredTimes.java");
    private static final Path CLOCK_TICKER = PACKAGE.resolve("skillclock/ClockTicker.java");
    // Attachments de número que não guardam um momento do relógio do mundo
    private static final List<String> NOT_TIMES = List.of("THIRST_TICKS");

    private static String className(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - ".java".length());
    }

    private static void assertNone(String problem, List<String> found) {
        assertTrue(found.isEmpty(), () -> problem + ":\n  " + String.join("\n  ", found));
    }

    // O NeoForge derruba o jogo ao abrir se uma classe marcada não tiver nenhum evento
    @Test
    void everyEventClassHasAnEvent() {
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(JAVA, ".java")) {
            String text = ProjectFiles.text(file);
            if (text.contains("\n@EventBusSubscriber") && !text.contains("@SubscribeEvent")) {
                problems.add(ProjectFiles.name(file));
            }
        }
        assertNone("Classes com @EventBusSubscriber e nenhum @SubscribeEvent", problems);
    }

    // Fora da lista, a recarga fica presa se o relógio do mundo voltar (ver StoredTimes)
    @Test
    void everySavedTimeIsInStoredTimes() {
        String stored = ProjectFiles.text(STORED_TIMES);
        Pattern attachment = Pattern.compile("AttachmentType<Long>>\\s+([A-Z0-9_]+)\\s*=");
        List<String> problems = new ArrayList<>();
        int found = 0;
        for (Path file : ProjectFiles.list(PACKAGE.resolve("registry"), ".java")) {
            Matcher matcher = attachment.matcher(ProjectFiles.text(file));
            while (matcher.find()) {
                found++;
                String name = className(file) + "." + matcher.group(1);
                if (!NOT_TIMES.contains(matcher.group(1)) && !Pattern.compile("\\b" + name + "\\b").matcher(stored).find()) {
                    problems.add(name);
                }
            }
        }
        assertTrue(found > 0, "Não achei nenhum AttachmentType<Long>: o teste precisa acompanhar o código");
        assertNone("Tempos salvos que faltam no StoredTimes", problems);
    }

    // Um relógio que ninguém chama nunca aparece na tela: o lugar dele é num grupo do ClockTicker (ou no tick da própria
    // skill, e aí ele é private)
    @Test
    void everyPublicClockIsCalled() {
        List<Path> files = ProjectFiles.list(JAVA, ".java");
        StringBuilder all = new StringBuilder();
        files.forEach(file -> all.append(ProjectFiles.text(file)));
        List<String> problems = new ArrayList<>();
        for (Path file : files) {
            String name = className(file);
            if (ProjectFiles.text(file).contains("public static void syncClock(ServerPlayer")
                    && all.indexOf(name + "::syncClock") < 0 && all.indexOf(name + ".syncClock(") < 0) {
                problems.add(ProjectFiles.name(file));
            }
        }
        assertNone("Skills com syncClock que faltam no ClockTicker", problems);
    }

    // Cada grupo é um bit de um long
    @Test
    void theTickerHasRoomForEveryGroup() {
        Matcher matcher = Pattern.compile("(?m)^\\s+group\\(").matcher(ProjectFiles.text(CLOCK_TICKER));
        long groups = matcher.results().count();
        assertFalse(groups == 0, "Não achei os grupos do ClockTicker: o teste precisa acompanhar o código");
        assertTrue(groups <= Long.SIZE, "O ClockTicker só aguenta " + Long.SIZE + " grupos, e tem " + groups);
    }

    // Um lote sem send() não desenha nada
    @Test
    void everyParticleBatchIsSent() {
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(JAVA, ".java")) {
            String text = ProjectFiles.text(file);
            long created = Pattern.compile("ParticleBatch \\w+ = ").matcher(text).results().count();
            long sent = Pattern.compile("\\bbatch\\.send\\(\\)").matcher(text).results().count();
            if (created != sent) {
                problems.add(ProjectFiles.name(file) + ": " + created + " criados, " + sent + " enviados");
            }
        }
        assertNone("ParticleBatch sem send()", problems);
    }
}
