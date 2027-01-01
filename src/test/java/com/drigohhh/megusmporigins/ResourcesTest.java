package com.drigohhh.megusmporigins;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.drigohhh.megusmporigins.ProjectFiles.ASSETS;
import static com.drigohhh.megusmporigins.ProjectFiles.DATA;
import static com.drigohhh.megusmporigins.ProjectFiles.JAVA;
import static com.drigohhh.megusmporigins.ProjectFiles.MODID;
import static com.drigohhh.megusmporigins.ProjectFiles.RESOURCES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Os arquivos de src/main/resources: um nome errado neles não quebra a build, só faz a skill, o texto, o som ou a textura
// não aparecer no jogo.
class ResourcesTest {
    private static final Path ORIGINS = DATA.resolve("origins");
    private static final Path POWERS = DATA.resolve("powers");
    private static final Pattern OWN_COMMAND = Pattern.compile("\\b" + MODID + "_[a-z0-9_]+");
    // %s, %1$s, %d... (o %% é um % de verdade)
    private static final Pattern PLACEHOLDER = Pattern.compile("%(?:\\d+\\$)?[a-zA-Z]");

    private static void assertNone(String problem, Collection<String> found) {
        assertTrue(found.isEmpty(), () -> problem + ":\n  " + String.join("\n  ", found));
    }

    private static List<String> strings(JsonObject object, String key) {
        List<String> values = new ArrayList<>();
        if (object.has(key)) {
            object.getAsJsonArray(key).forEach(value -> values.add(value.getAsString()));
        }
        return values;
    }

    private static Set<String> ids(Path folder) {
        Set<String> ids = new TreeSet<>();
        ProjectFiles.list(folder, ".json").forEach(file -> ids.add(ProjectFiles.id(folder, file)));
        return ids;
    }

    private static JsonObject lang(String language) {
        return ProjectFiles.object(ASSETS.resolve("lang/" + language + ".json"));
    }

    // Um arquivo de assets/<mod>/<pasta> pelo id dele; o que é de outro mod ou do Minecraft não dá para conferir daqui
    private static boolean missing(String id, String folder, String extension) {
        return id.startsWith(MODID + ":")
                && !Files.exists(ASSETS.resolve(folder).resolve(id.substring(MODID.length() + 1) + extension));
    }

    @Test
    void everyJsonIsValid() {
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(RESOURCES, ".json", ".mcmeta")) {
            try {
                ProjectFiles.json(file);
            } catch (RuntimeException e) {
                problems.add(e.getMessage());
            }
        }
        assertNone("JSON com erro", problems);
    }

    @Test
    void everyPowerOfAnOriginExists() {
        Set<String> powers = ids(POWERS);
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(ORIGINS, ".json")) {
            JsonObject origin = ProjectFiles.object(file);
            List<String> used = strings(origin, "powers");
            Set<String> owned = new HashSet<>(used);
            if (origin.has("tier_powers")) {
                for (JsonElement tier : origin.getAsJsonArray("tier_powers")) {
                    for (String removed : strings(tier.getAsJsonObject(), "remove")) {
                        if (!owned.remove(removed)) {
                            problems.add(ProjectFiles.name(file) + " tira na evolução um poder que não tinha: " + removed);
                        }
                    }
                    List<String> added = strings(tier.getAsJsonObject(), "add");
                    owned.addAll(added);
                    used.addAll(added);
                }
            }
            for (String power : used) {
                if (power.startsWith(MODID + ":") && !powers.contains(power)) {
                    problems.add(ProjectFiles.name(file) + " usa um poder que não existe: " + power);
                }
            }
        }
        assertNone("Poderes das origins", problems);
    }

    @Test
    void everyOriginIsInALayerThatExists() {
        Set<String> listed = new TreeSet<>();
        for (Path file : ProjectFiles.list(RESOURCES.resolve("data"), ".json")) {
            if (file.getParent().endsWith("origin_layers")) {
                listed.addAll(strings(ProjectFiles.object(file), "origins"));
            }
        }
        listed.removeIf(id -> !id.startsWith(MODID + ":"));
        assertEquals(ids(ORIGINS), listed, "As origins das camadas (origin_layers) e os arquivos de origins/ não batem");
    }

    @Test
    void everyCommandOfAPowerIsRegistered() {
        Set<String> registered = new HashSet<>();
        for (Path file : ProjectFiles.list(JAVA, ".java")) {
            Matcher matcher = Pattern.compile("\"(" + MODID + "_[a-z0-9_]+)\"").matcher(ProjectFiles.text(file));
            while (matcher.find()) {
                registered.add(matcher.group(1));
            }
        }
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(POWERS, ".json")) {
            for (String command : commands(ProjectFiles.json(file), new LinkedHashSet<>())) {
                Matcher matcher = OWN_COMMAND.matcher(command);
                while (matcher.find()) {
                    if (!registered.contains(matcher.group())) {
                        problems.add(ProjectFiles.name(file) + ": " + matcher.group());
                    }
                }
            }
        }
        assertNone("Comandos que os poderes usam e o código não registra", problems);
    }

    private static Set<String> commands(JsonElement element, Set<String> found) {
        if (element instanceof JsonArray array) {
            array.forEach(child -> commands(child, found));
        } else if (element instanceof JsonObject object) {
            object.entrySet().forEach(entry -> {
                if (entry.getKey().equals("command") && entry.getValue().isJsonPrimitive()) {
                    found.add(entry.getValue().getAsString());
                } else {
                    commands(entry.getValue(), found);
                }
            });
        }
        return found;
    }

    @Test
    void bothLanguagesHaveTheSameTexts() {
        JsonObject english = lang("en_us");
        JsonObject portuguese = lang("pt_br");
        Set<String> onlyEnglish = new TreeSet<>(english.keySet());
        onlyEnglish.removeAll(portuguese.keySet());
        assertNone("Textos que faltam no pt_br.json", onlyEnglish);
        Set<String> onlyPortuguese = new TreeSet<>(portuguese.keySet());
        onlyPortuguese.removeAll(english.keySet());
        assertNone("Textos que faltam no en_us.json", onlyPortuguese);

        List<String> problems = new ArrayList<>();
        for (String key : english.keySet()) {
            if (!placeholders(english.get(key).getAsString()).equals(placeholders(portuguese.get(key).getAsString()))) {
                problems.add(key);
            }
        }
        assertNone("Textos em que os %s dos dois idiomas não batem", problems);
    }

    private static Map<String, Integer> placeholders(String text) {
        Map<String, Integer> found = new HashMap<>();
        Matcher matcher = PLACEHOLDER.matcher(text.replace("%%", ""));
        while (matcher.find()) {
            found.merge(matcher.group(), 1, Integer::sum);
        }
        return found;
    }

    @Test
    void everyTextOfTheCodeIsTranslated() {
        Set<String> keys = lang("en_us").keySet();
        // Só as chaves inteiras: as que terminam em "." ou "_" são completadas pelo código
        Pattern translatable = Pattern.compile("translatable\\(\\s*\"([^\"]*\\b" + MODID + "\\b[^\"]*[^\"._])\"\\s*[,)]");
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(JAVA, ".java")) {
            Matcher matcher = translatable.matcher(ProjectFiles.text(file));
            while (matcher.find()) {
                if (!keys.contains(matcher.group(1))) {
                    problems.add(ProjectFiles.name(file) + ": " + matcher.group(1));
                }
            }
        }
        assertNone("Textos usados no código sem tradução", problems);
    }

    @Test
    void everySoundExists() {
        JsonObject sounds = ProjectFiles.object(ASSETS.resolve("sounds.json"));
        Set<String> keys = lang("en_us").keySet();
        List<String> problems = new ArrayList<>();
        for (String event : sounds.keySet()) {
            JsonObject sound = sounds.getAsJsonObject(event);
            if (sound.has("subtitle") && !keys.contains(sound.get("subtitle").getAsString())) {
                problems.add(event + ": legenda sem tradução, " + sound.get("subtitle").getAsString());
            }
            for (JsonElement entry : sound.getAsJsonArray("sounds")) {
                boolean isObject = entry.isJsonObject();
                // Um "type": "event" aponta para outro som, não para um arquivo
                if (isObject && entry.getAsJsonObject().has("type")
                        && entry.getAsJsonObject().get("type").getAsString().equals("event")) {
                    continue;
                }
                String id = (isObject ? entry.getAsJsonObject().get("name") : entry).getAsString();
                if (missing(id, "sounds", ".ogg")) {
                    problems.add(event + ": arquivo que não existe, " + id);
                }
            }
        }
        assertNone("Sons", problems);
    }

    @Test
    void everyModelAndTextureExists() {
        List<String> problems = new ArrayList<>();
        for (Path file : ProjectFiles.list(ASSETS.resolve("models"), ".json")) {
            JsonObject model = ProjectFiles.object(file);
            if (model.has("parent") && missing(model.get("parent").getAsString(), "models", ".json")) {
                problems.add(ProjectFiles.name(file) + ": modelo " + model.get("parent").getAsString());
            }
            if (model.has("textures")) {
                model.getAsJsonObject("textures").entrySet().forEach(texture -> {
                    if (missing(texture.getValue().getAsString(), "textures", ".png")) {
                        problems.add(ProjectFiles.name(file) + ": textura " + texture.getValue().getAsString());
                    }
                });
            }
            if (model.has("overrides")) {
                for (JsonElement override : model.getAsJsonArray("overrides")) {
                    String target = override.getAsJsonObject().get("model").getAsString();
                    if (missing(target, "models", ".json")) {
                        problems.add(ProjectFiles.name(file) + ": modelo " + target);
                    }
                }
            }
        }
        for (Path file : ProjectFiles.list(ASSETS.resolve("blockstates"), ".json")) {
            for (String model : models(ProjectFiles.json(file), new LinkedHashSet<>())) {
                if (missing(model, "models", ".json")) {
                    problems.add(ProjectFiles.name(file) + ": modelo " + model);
                }
            }
        }
        for (Path file : ProjectFiles.list(ASSETS.resolve("particles"), ".json")) {
            for (String texture : strings(ProjectFiles.object(file), "textures")) {
                if (missing(texture, "textures/particle", ".png")) {
                    problems.add(ProjectFiles.name(file) + ": textura " + texture);
                }
            }
        }
        // E as que o código pede pelo caminho inteiro
        Pattern ownTexture = Pattern.compile("(?:MeguSMPOrigins\\.id|MODID,|(?<![\\w.])id)\\s*\\(?\\s*\"(textures/[^\"]+\\.png)\"");
        for (Path file : ProjectFiles.list(JAVA, ".java")) {
            Matcher matcher = ownTexture.matcher(ProjectFiles.text(file));
            while (matcher.find()) {
                if (!Files.exists(ASSETS.resolve(matcher.group(1)))) {
                    problems.add(ProjectFiles.name(file) + ": textura " + matcher.group(1));
                }
            }
        }
        assertNone("Modelos e texturas que não existem", problems);
    }

    private static Set<String> models(JsonElement element, Set<String> found) {
        if (element instanceof JsonArray array) {
            array.forEach(child -> models(child, found));
        } else if (element instanceof JsonObject object) {
            object.entrySet().forEach(entry -> {
                if (entry.getKey().equals("model")) {
                    found.add(entry.getValue().getAsString());
                } else {
                    models(entry.getValue(), found);
                }
            });
        }
        return found;
    }
}
