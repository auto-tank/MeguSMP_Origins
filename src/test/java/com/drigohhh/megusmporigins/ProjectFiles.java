package com.drigohhh.megusmporigins;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.internal.LazilyParsedNumber;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

// Os arquivos do projeto, lidos do jeito que estão no disco. Os testes daqui não abrem o Minecraft: conferem o que o
// compilador não vê (os JSONs, as traduções, os sons, as listas que precisam andar juntas com o código).
final class ProjectFiles {
    static final String MODID = "megusmp_origins";
    static final Path ROOT = findRoot();
    static final Path JAVA = ROOT.resolve("src/main/java");
    static final Path RESOURCES = ROOT.resolve("src/main/resources");
    static final Path ASSETS = RESOURCES.resolve("assets").resolve(MODID);
    static final Path DATA = RESOURCES.resolve("data").resolve(MODID);

    private ProjectFiles() {}

    // O teste pode rodar de uma subpasta (run/...): sobe até achar o projeto
    private static Path findRoot() {
        Path folder = Path.of("").toAbsolutePath();
        while (folder != null && !Files.exists(folder.resolve("settings.gradle"))) {
            folder = folder.getParent();
        }
        if (folder == null) {
            throw new IllegalStateException("Não achei a pasta do projeto a partir de " + Path.of("").toAbsolutePath());
        }
        return folder;
    }

    static List<Path> list(Path folder, String... extensions) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> Stream.of(extensions).anyMatch(extension -> file.toString().endsWith(extension)))
                    .sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String text(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler " + name(file), e);
        }
    }

    // O caminho a partir da raiz do projeto, para as mensagens
    static String name(Path file) {
        return ROOT.relativize(file).toString().replace('\\', '/');
    }

    // O id de um arquivo de data/<mod>/<pasta>: powers/abysswalker/riftwalk.json → megusmp_origins:abysswalker/riftwalk
    static String id(Path folder, Path file) {
        String path = folder.relativize(file).toString().replace('\\', '/');
        return MODID + ":" + path.substring(0, path.lastIndexOf('.'));
    }

    static JsonObject object(Path file) {
        return json(file).getAsJsonObject();
    }

    // Lê um JSON recusando o que o Gson aceitaria calado: uma chave repetida (a segunda apagaria a primeira)
    static JsonElement json(Path file) {
        try (JsonReader reader = new JsonReader(new StringReader(text(file)))) {
            JsonElement element = read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new JsonParseException("sobrou texto depois do fim");
            }
            return element;
        } catch (IOException | RuntimeException e) {
            throw new JsonParseException(name(file) + ": " + e.getMessage(), e);
        }
    }

    private static JsonElement read(JsonReader reader) throws IOException {
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (object.has(key)) {
                        throw new JsonParseException("chave repetida: " + reader.getPath());
                    }
                    object.add(key, read(reader));
                }
                reader.endObject();
                return object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    array.add(read(reader));
                }
                reader.endArray();
                return array;
            }
            case NUMBER -> {
                return new JsonPrimitive(new LazilyParsedNumber(reader.nextString()));
            }
            case BOOLEAN -> {
                return new JsonPrimitive(reader.nextBoolean());
            }
            case NULL -> {
                reader.nextNull();
                return JsonNull.INSTANCE;
            }
            default -> {
                return new JsonPrimitive(reader.nextString());
            }
        }
    }
}
