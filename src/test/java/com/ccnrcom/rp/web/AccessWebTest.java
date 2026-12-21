/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.web;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@SuppressWarnings("try") // try-with-resources 管理监听端口，测试从真实入口读取地址。
class AccessWebTest {
    @TempDir
    Path directory;

    private final HttpClient client =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @Test
    void createsDefaultsAndHonorsExplicitSettings() throws IOException {
        Path config = directory.resolve("web.json");
        assertEquals(new AccessWeb.Settings(true, 18765, true), AccessWeb.Settings.load(config));
        assertTrue(Files.exists(config));
        Files.writeString(config, "{\"enabled\":false,\"port\":19080,\"openBrowser\":false}");
        assertEquals(new AccessWeb.Settings(false, 19080, false), AccessWeb.Settings.load(config));
        Files.writeString(config, "{\"port\":65536}");
        assertThrows(IOException.class, () -> AccessWeb.Settings.load(config));
    }

    @Test
    void occupiedPortFallsBackAndPrivateEntryIsRemovedOnStop() throws Exception {
        Path entry = directory.resolve("open.html");
        try (ServerSocket occupied = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
                AccessWeb web =
                        new AccessWeb(directory, occupied.getLocalPort(), Runnable::run, request -> new JsonObject())) {
            URI url = entryUrl();
            assertNotEquals(occupied.getLocalPort(), url.getPort());
            var acl = Files.getFileAttributeView(entry, AclFileAttributeView.class);
            if (acl == null) {
                assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(entry));
            } else {
                assertEquals(1, acl.getAcl().size());
            }
            var page = send(request(url, "/"));
            assertEquals(200, page.statusCode());
            assertFalse(page.body().contains(url.getFragment()));
            assertEquals("no-store", page.headers().firstValue("Cache-Control").orElseThrow());
            assertEquals(200, send(authorized(url, "/api/state")).statusCode());
        }
        assertFalse(Files.exists(entry));
    }

    @Test
    void rejectsUnauthorizedCrossOriginOrInvalidRequestsBeforeScheduling() throws Exception {
        ArrayBlockingQueue<Runnable> tasks = new ArrayBlockingQueue<>(8);
        try (AccessWeb web = new AccessWeb(directory, 0, tasks::add, request -> new JsonObject())) {
            URI url = entryUrl();
            assertEquals(401, send(request(url, "/api/state")).statusCode());
            assertEquals(401, send(post(request(url, "/api/save"), "{}")).statusCode());
            assertEquals(
                    403,
                    send(authorized(url, "/api/state").header("Origin", "null")).statusCode());
            assertEquals(405, send(authorized(url, "/api/save")).statusCode());
            assertEquals(400, send(post(authorized(url, "/api/save"), "[]")).statusCode());
            assertEquals(
                    413,
                    send(post(authorized(url, "/api/save"), " ".repeat(1048577)))
                            .statusCode());
            assertTrue(tasks.isEmpty());
        }
    }

    @Test
    void policyRunsOnSuppliedThreadAndReturnsChineseValidationError() throws Exception {
        ArrayBlockingQueue<Runnable> tasks = new ArrayBlockingQueue<>(1);
        Thread testThread = Thread.currentThread();
        try (AccessWeb web = new AccessWeb(directory, 0, tasks::add, request -> {
            assertSame(testThread, Thread.currentThread());
            if (request == null) {
                return new JsonObject();
            }
            if (!request.has("name")) {
                throw new IllegalArgumentException("请填写名称");
            }
            return request;
        })) {
            URI url = entryUrl();
            for (String body : new String[] {null, "{\"name\":\"测试\"}", "{}"}) {
                var builder = body == null ? authorized(url, "/api/state") : post(authorized(url, "/api/save"), body);
                var result = client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString());
                Runnable task = tasks.poll(5, TimeUnit.SECONDS);
                assertNotNull(task);
                task.run();
                var response = result.get(5, TimeUnit.SECONDS);
                if ("{}".equals(body)) {
                    assertEquals(400, response.statusCode());
                    assertEquals(
                            "请填写名称",
                            JsonParser.parseString(response.body())
                                    .getAsJsonObject()
                                    .get("error")
                                    .getAsString());
                } else {
                    assertEquals(200, response.statusCode());
                    assertEquals(body == null ? "{}" : body, response.body());
                }
            }
        }
    }

    @Test
    void queuedSaveCannotRunAfterShutdown() throws Exception {
        ArrayBlockingQueue<Runnable> tasks = new ArrayBlockingQueue<>(1);
        JsonObject state = new JsonObject();
        Runnable task;
        try (AccessWeb web = new AccessWeb(directory, 0, tasks::add, request -> {
            state.addProperty("saved", true);
            return state;
        })) {
            var save = post(authorized(entryUrl(), "/api/save"), "{}").build();
            client.sendAsync(save, HttpResponse.BodyHandlers.discarding());
            task = tasks.poll(5, TimeUnit.SECONDS);
            assertNotNull(task);
        }
        task.run();
        assertFalse(state.has("saved"));
    }

    private URI entryUrl() throws IOException {
        var match = Pattern.compile("http://127\\.0\\.0\\.1:\\d+/#[-_a-zA-Z0-9]{43}")
                .matcher(Files.readString(directory.resolve("open.html")));
        assertTrue(match.find());
        return URI.create(match.group());
    }

    private static HttpRequest.Builder request(URI url, String path) {
        return HttpRequest.newBuilder(url.resolve(path)).timeout(Duration.ofSeconds(5));
    }

    private static HttpRequest.Builder authorized(URI url, String path) {
        return request(url, path).header("Authorization", "Bearer " + url.getFragment());
    }

    private static HttpRequest.Builder post(HttpRequest.Builder request, String body) {
        return request.POST(HttpRequest.BodyPublishers.ofString(body));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
