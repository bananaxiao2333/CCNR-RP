/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.util.JsonUtil;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 服务端装备档案。仅集成服房主可在首次建档时导入本地旧档。 */
public final class OutfitStore {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final int MAX_BYTES = 64 * 1024;
    private static Store current;

    private OutfitStore() {}

    private static Store store() {
        if (current == null) {
            var server = ServerLifecycleHooks.getCurrentServer();
            var owner = server != null && !server.isDedicatedServer() ? server.getSingleplayerProfile() : null;
            current = new Store(FMLPaths.CONFIGDIR.get().resolve("ccnr_rp"), owner == null ? null : owner.getId());
        }
        return current;
    }

    public static synchronized JsonObject get(UUID id) {
        return id == null ? new JsonObject() : store().get(id);
    }

    public static synchronized boolean save(UUID id, String section, JsonObject data) {
        return id != null && store().save(id, section, data);
    }

    public static synchronized void clear() {
        current = null;
    }

    static final class Store {
        private final Path config;
        private final UUID owner;
        // 仅加速查询，写入前重读，防止覆盖运行中被修改或损坏的档案。
        private final LinkedHashMap<UUID, JsonObject> cache = new LinkedHashMap<>(16, 0.75f, true);

        Store(Path config, UUID owner) {
            this.config = config;
            this.owner = owner;
        }

        JsonObject get(UUID id) {
            try {
                var root = cache.get(id);
                if (root == null) {
                    root = load(id);
                    remember(id, root);
                }
                return root.deepCopy();
            } catch (IOException | RuntimeException | StackOverflowError e) {
                LOGGER.warn("[CCNR-RP] 无法读取装备档案 {}: {}", id, e.toString());
                return new JsonObject();
            }
        }

        boolean save(UUID id, String section, JsonObject data) {
            if (section == null || data == null) return false;
            String profession = null;
            switch (section) {
                case "tools" -> {
                    var key = data.get("professionId");
                    if (key == null
                            || !key.isJsonPrimitive()
                            || !key.getAsJsonPrimitive().isString()) return false;
                    profession = key.getAsString();
                    if (profession.isBlank()) return false;
                }
                case "titles", "gear" -> {}
                default -> {
                    return false;
                }
            }
            try {
                var root = load(id);
                if (profession != null) {
                    if (!root.has("tools")) root.add("tools", new JsonObject());
                    var tools = root.getAsJsonObject("tools");
                    var previous = tools.getAsJsonObject(profession);
                    var merged = data.deepCopy();
                    // Omission means the weapons UI is hidden. An explicit empty object still clears a loadout.
                    if (!merged.has("guns") && previous != null && previous.has("guns"))
                        merged.add("guns", previous.get("guns").deepCopy());
                    tools.add(profession, merged);
                } else {
                    root.add(section, data.deepCopy());
                }
                write(file(id), root);
                remember(id, root);
                return true;
            } catch (IOException | RuntimeException | StackOverflowError e) {
                cache.remove(id);
                LOGGER.warn("[CCNR-RP] 无法保存装备档案 {}: {}", id, e.toString());
                return false;
            }
        }

        private void remember(UUID id, JsonObject root) {
            cache.put(id, root);
            if (cache.size() > 256) cache.remove(cache.keySet().iterator().next());
        }

        private Path file(UUID id) {
            return config.resolve("equipment/players").resolve(id + ".json");
        }

        private JsonObject load(UUID id) throws IOException {
            Path target = file(id);
            if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) {
                var root = read(target);
                for (String section : new String[] {"titles", "gear", "tools"}) {
                    if (root.has(section) && !root.get(section).isJsonObject()) throw new IOException(section);
                }
                return root;
            }
            var root = new JsonObject();
            if (id.equals(owner)) {
                Path titles = config.resolve("title-preview-" + id + ".json");
                Path gear = config.resolve("appearance-" + id + ".json");
                if (!Files.notExists(titles)) root.add("titles", read(titles));
                if (!Files.notExists(gear)) root.add("gear", read(gear));
                if (root.size() > 0) write(target, root);
            }
            return root;
        }

        private static JsonObject read(Path path) throws IOException {
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_BYTES) {
                throw new IOException("Invalid equipment file: " + path);
            }
            // 使用严格读取器，避免宽松解析将残缺文件当作可覆盖的有效对象。
            try (var reader = new JsonReader(Files.newBufferedReader(path, StandardCharsets.UTF_8))) {
                JsonElement root = JsonUtil.GSON.getAdapter(JsonElement.class).read(reader);
                if (!root.isJsonObject() || reader.peek() != JsonToken.END_DOCUMENT)
                    throw new IOException(path.toString());
                return root.getAsJsonObject();
            }
        }

        private static void write(Path path, JsonObject root) throws IOException {
            // 紧凑编码，计量与落盘使用同一份字节，保留外观数组中的空槽位。
            byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) throw new IOException("Equipment exceeds 64 KiB");
            Files.createDirectories(path.getParent());
            Path tmp = Files.createTempFile(path.getParent(), "outfit-", ".tmp");
            try {
                Files.write(tmp, bytes);
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
    }
}
