package com.solace.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.solace.SolaceClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("solace.json");

    private static SolaceConfig config = new SolaceConfig();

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
        config.sanitize();
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(config, writer);
            }
        } catch (IOException e) {
            SolaceClient.LOGGER.error("Failed to save config/solace.json", e);
        }
    }
}
