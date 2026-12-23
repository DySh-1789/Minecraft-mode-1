package com.solace.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.solace.SolaceClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("solace.json");

    private static volatile SolaceConfig config = new SolaceConfig();

    private ConfigManager() {
    }

    public static SolaceConfig get() {
        return config;
    }

    public static void load() {
        if (!Files.exists(CONFIG_PATH)) {
            config = new SolaceConfig();
            save();
            return;
        }

        try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
            SolaceConfig loaded = GSON.fromJson(reader, SolaceConfig.class);
            if (loaded == null) {
                loaded = new SolaceConfig();
            }
            loaded.sanitize();
            config = loaded;
        } catch (IOException | JsonParseException e) {
            SolaceClient.LOGGER.warn("Failed to read config/solace.json, resetting to defaults", e);
            config = new SolaceConfig();
            save();
        }
    }

    public static void save() {
        SolaceConfig current = config;
        current.sanitize();
        Path parent = CONFIG_PATH.getParent();
        Path tmp = parent.resolve("solace.json.tmp");
        try {
            Files.createDirectories(parent);
            try (Writer writer = Files.newBufferedWriter(tmp)) {
                GSON.toJson(current, writer);
            }
            try {
                Files.move(tmp, CONFIG_PATH, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, CONFIG_PATH, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            SolaceClient.LOGGER.error("Failed to save config/solace.json", e);
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }
}
