package com.techmonkey.recipekeeper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.world.level.validation.DirectoryValidator;

/**
 * The data pack that holds every recipe edit: config/recipe-keeper/recipe-keeper-edits.
 * Plain recipe JSON files, so they can also be edited by hand followed by /reload.
 */
public final class EditsPack {
    public static final Path ROOT = FabricLoader.getInstance().getConfigDir().resolve("recipe-keeper");
    public static final String FOLDER_NAME = "recipe-keeper-edits";
    public static final Path PACK = ROOT.resolve(FOLDER_NAME);
    public static final String PACK_ID = "file/" + FOLDER_NAME;
    /** Data pack format for Minecraft 26.4. */
    private static final int PACK_FORMAT = 129;
    public static final String DISABLED_MARKER = "recipe_keeper_disabled";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private EditsPack() {
    }

    public static RepositorySource createSource(DirectoryValidator validator) {
        createIfMissing();
        PackSource source = PackSource.create(name -> Component.literal("").append(name).append(" (Recipe Keeper)"), true);
        return new FolderRepositorySource(ROOT, PackType.SERVER_DATA, source, validator);
    }

    /** Creates the pack the first time, starting it with the recipes that ship in the mod. */
    public static synchronized void createIfMissing() {
        if (Files.isDirectory(PACK)) {
            return;
        }
        try {
            Files.createDirectories(PACK.resolve("data"));
            JsonObject pack = new JsonObject();
            pack.addProperty("description", "Recipe edits made with Recipe Keeper");
            pack.addProperty("min_format", PACK_FORMAT);
            pack.addProperty("max_format", PACK_FORMAT);
            JsonObject root = new JsonObject();
            root.add("pack", pack);
            writeJson(PACK.resolve("pack.mcmeta"), root);
            copyDefaults();
            RecipeKeeper.LOGGER.info("Recipe Keeper: created {}", PACK);
        } catch (IOException e) {
            RecipeKeeper.LOGGER.error("Recipe Keeper: could not create {}", PACK, e);
        }
    }

    private static void copyDefaults() throws IOException {
        ModContainer container = FabricLoader.getInstance().getModContainer(RecipeKeeper.MOD_ID).orElseThrow();
        Path defaults = container.findPath("defaults/data").orElse(null);
        if (defaults == null) {
            return;
        }
        Path target = PACK.resolve("data");
        try (Stream<Path> files = Files.walk(defaults)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                if (Files.isDirectory(file)) {
                    continue;
                }
                Path destination = target.resolve(defaults.relativize(file).toString());
                Files.createDirectories(destination.getParent());
                Files.copy(file, destination);
            }
        }
    }

    public static Path fileFor(Identifier recipeId) {
        return PACK.resolve("data").resolve(recipeId.getNamespace()).resolve("recipe").resolve(recipeId.getPath() + ".json");
    }

    public static boolean hasFile(Identifier recipeId) {
        return Files.isRegularFile(fileFor(recipeId));
    }

    public static boolean isDisabledFile(Identifier recipeId) {
        JsonObject json = read(recipeId);
        return json != null && json.has(DISABLED_MARKER);
    }

    public static JsonObject read(Identifier recipeId) {
        Path file = fileFor(recipeId);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, JsonObject.class);
        } catch (Exception e) {
            return null;
        }
    }

    public static void write(Identifier recipeId, JsonObject json) throws IOException {
        createIfMissing();
        Path file = fileFor(recipeId);
        Files.createDirectories(file.getParent());
        writeJson(file, json);
    }

    public static void delete(Identifier recipeId) throws IOException {
        Files.deleteIfExists(fileFor(recipeId));
    }

    /** A file that makes the game skip the recipe with this id, from any pack or mod. */
    public static JsonObject disabledStub() {
        JsonObject condition = new JsonObject();
        condition.addProperty("condition", "fabric:all_mods_loaded");
        com.google.gson.JsonArray values = new com.google.gson.JsonArray();
        values.add(DISABLED_MARKER);
        condition.add("values", values);
        com.google.gson.JsonArray conditions = new com.google.gson.JsonArray();
        conditions.add(condition);
        JsonObject json = new JsonObject();
        json.add("fabric:load_conditions", conditions);
        json.addProperty(DISABLED_MARKER, "This recipe is disabled by Recipe Keeper. Delete this file or use /editrecipe restore to bring it back.");
        return json;
    }

    /** Every recipe id that has a file in the edits pack. */
    public static List<Identifier> listFiles() {
        List<Identifier> ids = new ArrayList<>();
        Path data = PACK.resolve("data");
        if (!Files.isDirectory(data)) {
            return ids;
        }
        try (Stream<Path> namespaces = Files.list(data)) {
            for (Path namespace : (Iterable<Path>) namespaces::iterator) {
                Path recipes = namespace.resolve("recipe");
                if (!Files.isDirectory(recipes)) {
                    continue;
                }
                try (Stream<Path> files = Files.walk(recipes)) {
                    for (Path file : (Iterable<Path>) files::iterator) {
                        String name = recipes.relativize(file).toString().replace('\\', '/');
                        if (name.endsWith(".json")) {
                            Identifier id = Identifier.tryParse(namespace.getFileName() + ":" + name.substring(0, name.length() - 5));
                            if (id != null) {
                                ids.add(id);
                            }
                        }
                    }
                }
            }
        } catch (IOException e) {
            RecipeKeeper.LOGGER.warn("Recipe Keeper: could not list {}", data, e);
        }
        ids.sort(java.util.Comparator.comparing(Identifier::toString));
        return ids;
    }

    /** Reloads data packs so every player gets the new recipes right away. */
    public static void reload(MinecraftServer server, Runnable whenDone) {
        PackRepository repository = server.getPackRepository();
        repository.reload();
        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        if (!selected.contains(PACK_ID) && repository.isAvailable(PACK_ID)) {
            selected.add(PACK_ID);
        }
        server.reloadResources(selected).whenComplete((result, error) -> server.execute(() -> {
            if (error != null) {
                RecipeKeeper.LOGGER.error("Recipe Keeper: reload failed", error);
            }
            whenDone.run();
        }));
    }

    private static void writeJson(Path file, JsonObject json) throws IOException {
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            GSON.toJson(json, writer);
            writer.write("\n");
        }
    }
}
