/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OutfitStoreTest {
    @TempDir
    Path config;

    private final UUID id = UUID.randomUUID();

    private Path file() {
        return config.resolve("equipment/players/" + id + ".json");
    }

    @Test
    void mergesCopiesAndReloads() {
        var store = new OutfitStore.Store(config, null);
        assertEquals(0, store.get(id).size());
        assertFalse(Files.exists(file()));
        var data = new JsonObject();
        data.addProperty("icon", "star");
        assertTrue(store.save(id, "titles", data));
        data.remove("icon");
        store.get(id).getAsJsonObject("titles").remove("icon");
        assertTrue(store.get(id).getAsJsonObject("titles").has("icon"));
        assertTrue(store.save(id, "gear", data));
        for (String profession : new String[] {"medic", "scout", "medic"}) {
            data.addProperty("professionId", profession);
            assertTrue(store.save(id, "tools", data));
        }
        var root = new OutfitStore.Store(config, null).get(id);
        assertEquals(3, root.size());
        assertEquals(2, root.getAsJsonObject("tools").size());
        assertEquals(data, root.getAsJsonObject("tools").get("medic"));
        assertEquals(0, store.get(UUID.randomUUID()).size());
    }

    @Test
    void rejectsInvalidSectionsAndMissingKeys() {
        var store = new OutfitStore.Store(config, null);
        var data = new JsonObject();
        assertFalse(store.save(id, "../titles", data));
        assertFalse(store.save(id, "tools", data));
        data.addProperty("professionId", " ");
        assertFalse(store.save(id, "tools", data));
        data.addProperty("professionId", 1);
        assertFalse(store.save(id, "tools", data));
        assertFalse(Files.exists(file()));
    }

    @Test
    void limitsCombinedUtf8Bytes() throws IOException {
        var store = new OutfitStore.Store(config, null);
        assertTrue(store.save(id, "titles", new JsonObject()));
        var data = new JsonObject();
        String value = "中".repeat(21000);
        data.addProperty("x", value);
        assertTrue(store.save(id, "gear", data));
        value += "a".repeat(65536 - (int) Files.size(file()));
        data.addProperty("x", value);
        assertTrue(store.save(id, "gear", data));
        assertEquals(65536, Files.size(file()));
        data.addProperty("x", value + "a");
        assertFalse(store.save(id, "gear", data));
        assertEquals(65536, Files.size(file()));
        assertEquals(value, store.get(id).getAsJsonObject("gear").get("x").getAsString());
    }

    @Test
    void neverOverwritesCorruptFilesEvenAfterCacheHit() throws IOException {
        var store = new OutfitStore.Store(config, null);
        assertTrue(store.save(id, "gear", new JsonObject()));
        for (String bad : new String[] {"{", "[]", "{}{}", "{\"tools\":false}", "x".repeat(65537)}) {
            Files.writeString(file(), bad);
            assertFalse(store.save(id, "titles", new JsonObject()));
            assertEquals(bad, Files.readString(file()));
        }
    }

    @Test
    void onlyIntegratedOwnerImportsOnce() throws IOException {
        Path title = config.resolve("title-preview-" + id + ".json");
        Files.writeString(title, "{\"icon\":\"star\"}");
        Files.writeString(config.resolve("appearance-" + id + ".json"), "{\"active\":2}");
        assertEquals(0, new OutfitStore.Store(config, null).get(id).size());
        assertEquals(0, new OutfitStore.Store(config, UUID.randomUUID()).get(id).size());
        assertFalse(Files.exists(file()));
        var root = new OutfitStore.Store(config, id).get(id);
        assertEquals(2, root.getAsJsonObject("gear").get("active").getAsInt());
        assertEquals("star", root.getAsJsonObject("titles").get("icon").getAsString());
        Files.writeString(title, "{}");
        assertEquals(root, new OutfitStore.Store(config, id).get(id));
    }
}
