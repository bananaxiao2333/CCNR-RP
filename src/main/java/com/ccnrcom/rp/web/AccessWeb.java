/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.web;

import com.ccnrcom.rp.util.JsonUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 每次开服独立的回环管理入口。HTTP 线程只接触请求数据，策略读写均交给服务器主线程。 */
public final class AccessWeb implements AutoCloseable {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final String LOOPBACK = "127.0.0.1";
    private static final int MAX_BODY = 1024 * 1024;
    private static AccessWeb active;

    private final HttpServer http;
    private final Executor mainThread;
    private final Function<JsonObject, JsonObject> policy;
    private final Path entry;
    private final String host;
    private final String token;
    private final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16), task -> {
                Thread thread = new Thread(task, "CCNR-RP Access HTTP");
                thread.setDaemon(true);
                return thread;
            });
    private volatile boolean closed;

    public static synchronized void start(MinecraftServer server) {
        stop();
        try {
            boolean test = Boolean.getBoolean("ccnr.web.test");
            if (!test && !server.isDedicatedServer()) {
                return;
            }
            Path directory = FMLPaths.CONFIGDIR.get().resolve("ccnr_rp/access");
            Settings settings = Settings.load(directory.resolve("web.json"));
            if (!settings.enabled()) {
                return;
            }
            active = new AccessWeb(
                    directory,
                    settings.port(),
                    server,
                    request -> request == null ? AccessPolicy.state(server) : AccessPolicy.save(server, request));
            LOGGER.info("[CCNR-RP] 本机管理服务已启动，地址 {}，请打开 {}", active.host, active.entry);
            if (!test && settings.openBrowser()) {
                active.openBrowser();
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.warn(
                    "[CCNR-RP] 本机管理服务启动失败，请检查 web.json 和目录权限（{}）", e.getClass().getSimpleName());
        }
    }

    public static synchronized void stop() {
        if (active != null) {
            active.close();
            active = null;
        }
    }

    record Settings(boolean enabled, int port, boolean openBrowser) {
        static Settings load(Path file) throws IOException {
            Settings defaults = new Settings(true, 18765, true);
            if (Files.notExists(file)) {
                if (!JsonUtil.atomicWrite(file, JsonUtil.GSON.toJsonTree(defaults))) {
                    throw new IOException();
                }
                return defaults;
            }
            JsonObject json = JsonUtil.readObject(file).orElseThrow(IOException::new);
            int port = json.has("port") ? Integer.parseInt(json.get("port").getAsString()) : defaults.port();
            if (port < 1 || port > 65535) {
                throw new IOException();
            }
            return new Settings(
                    !json.has("enabled") || json.get("enabled").getAsBoolean(),
                    port,
                    !json.has("openBrowser") || json.get("openBrowser").getAsBoolean());
        }
    }

    AccessWeb(Path directory, int port, Executor mainThread, Function<JsonObject, JsonObject> policy)
            throws IOException {
        this.mainThread = mainThread;
        this.policy = policy;
        entry = directory.resolve("open.html");
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        http = HttpServer.create();
        try {
            try {
                http.bind(new InetSocketAddress(LOOPBACK, port), 16);
            } catch (BindException occupied) {
                http.bind(new InetSocketAddress(LOOPBACK, 0), 16);
                LOGGER.warn(
                        "[CCNR-RP] 管理端口 {} 已被占用，本次改用 {}",
                        port,
                        http.getAddress().getPort());
            }
            host = LOOPBACK + ":" + http.getAddress().getPort();
            http.setExecutor(workers);
            http.createContext("/", this::handle);
            http.start();
            writeEntry();
        } catch (IOException | RuntimeException | LinkageError e) {
            http.stop(0);
            workers.shutdownNow();
            throw e;
        }
    }

    private String url() {
        return "http://" + host + "/#" + token;
    }

    // 在空的临时文件上先收紧权限，避免令牌曾短暂写入可公开读取的文件。
    private void writeEntry() throws IOException {
        Path temp = Files.createTempFile(entry.getParent(), "access-", ".tmp");
        try {
            AclFileAttributeView acl = Files.getFileAttributeView(temp, AclFileAttributeView.class);
            if (acl != null) {
                var user = temp.getFileSystem()
                        .getUserPrincipalLookupService()
                        .lookupPrincipalByName(System.getProperty("user.name"));
                acl.setAcl(List.of(AclEntry.newBuilder()
                        .setPrincipal(user)
                        .setType(AclEntryType.ALLOW)
                        .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                        .build()));
            } else {
                Files.setPosixFilePermissions(temp, PosixFilePermissions.fromString("rw-------"));
            }
            Files.writeString(
                    temp,
                    "<!doctype html><meta name=referrer content=no-referrer>"
                            + "<meta http-equiv=refresh content=\"0;url=" + url() + "\">");
            Files.move(temp, entry, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void openBrowser() {
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder command;
            if (os.startsWith("windows")) {
                command = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url());
            } else if (os.startsWith("mac")) {
                command = new ProcessBuilder("open", url());
            } else if (os.startsWith("linux")
                    && !System.getenv().getOrDefault("DISPLAY", "").isBlank()) {
                command = new ProcessBuilder("xdg-open", url());
            } else {
                return;
            }
            command.redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
                    .getOutputStream()
                    .close();
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[CCNR-RP] 无法打开默认浏览器，请手动打开 {}", entry);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var headers = exchange.getResponseHeaders();
            headers.set("Cache-Control", "no-store");
            headers.set("Connection", "close");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Referrer-Policy", "no-referrer");
            headers.set("Content-Security-Policy", "frame-ancestors 'none'; base-uri 'none'; connect-src 'self'");
            try {
                route(exchange);
            } catch (JsonParseException | IllegalArgumentException e) {
                error(exchange, 400, "请求格式错误，请提交 JSON 对象。");
            } catch (ExecutionException e) {
                if (e.getCause() instanceof IllegalArgumentException invalid && invalid.getMessage() != null) {
                    error(exchange, 400, invalid.getMessage());
                } else {
                    error(exchange, 500, "处理失败，请检查服务器状态。");
                }
            } catch (TimeoutException e) {
                error(exchange, 504, "服务器响应超时，请刷新后重试。");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void route(HttpExchange exchange)
            throws IOException, ExecutionException, InterruptedException, TimeoutException {
        var headers = exchange.getRequestHeaders();
        if (!List.of(host).equals(headers.get("Host"))
                || (headers.containsKey("Origin") && !List.of("http://" + host).equals(headers.get("Origin")))) {
            error(exchange, 403, "来源不受信任，请从本机入口打开。");
            return;
        }
        String path = exchange.getRequestURI().toString();
        boolean save = path.equals("/api/save");
        if (!save && !path.equals("/api/state") && !path.equals("/")) {
            error(exchange, 404, "地址不存在，请重新打开入口。");
            return;
        }
        if (!exchange.getRequestMethod().equals(save ? "POST" : "GET")) {
            error(exchange, 405, "请求方法错误。");
            return;
        }
        if (path.equals("/")) {
            try (var in = AccessWeb.class.getResourceAsStream("/ccnr/web/index.html")) {
                if (in == null) {
                    error(exchange, 500, "管理页面缺失，请检查模组安装。");
                } else {
                    send(exchange, 200, "text/html", in.readAllBytes());
                }
            }
            return;
        }
        List<String> auth = headers.get("Authorization");
        if (auth == null
                || auth.size() != 1
                || !MessageDigest.isEqual(
                        ("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                        auth.get(0).getBytes(StandardCharsets.UTF_8))) {
            error(exchange, 401, "授权已失效，请重新打开本机入口。");
            return;
        }
        JsonObject request = null;
        if (save) {
            byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) {
                error(exchange, 413, "请求超过 1 MiB，请减少提交内容。");
                return;
            }
            var data = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            if (!data.isJsonObject()) {
                throw new IllegalArgumentException();
            }
            request = data.getAsJsonObject();
        }
        String result = onServer(request);
        send(exchange, 200, "application/json", result.getBytes(StandardCharsets.UTF_8));
    }

    private String onServer(JsonObject request) throws InterruptedException, ExecutionException, TimeoutException {
        FutureTask<String> task = new FutureTask<>(() -> {
            if (closed) {
                throw new IllegalStateException();
            }
            return policy.apply(request).toString();
        });
        mainThread.execute(task);
        try {
            return task.get(10, TimeUnit.SECONDS);
        } finally {
            // 已超时但还未调度的保存不得在后续 tick 执行，绝不中断 MC 线程。
            task.cancel(false);
        }
    }

    private static void error(HttpExchange exchange, int status, String message) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("error", message);
        send(exchange, status, "application/json", json.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        http.stop(0);
        workers.shutdownNow();
        try {
            Files.deleteIfExists(entry);
        } catch (IOException | SecurityException e) {
            LOGGER.warn("[CCNR-RP] 本机入口已失效，请手动移除 {}", entry);
        }
    }
}
