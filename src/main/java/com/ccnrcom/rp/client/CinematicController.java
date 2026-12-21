/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** 部署时在下方中央显示徽章和职业信息，始终保留游戏视野。 */
public final class CinematicController {

    // 时间轴（ms）
    private static final long T_ICON_HOLD = 450;
    private static final long T_TYPE_MS = 45; // 每字
    private static final long T_LINE_GAP = 250;
    private static final long T_TEXT_WAIT = 2000;
    private static final long T_TEXT_FADE = 2000;

    private static JsonObject data;
    private static long startMs;
    /** 部署无线电数据（CinematicS2C 载荷 radio 字段；null=本次无无线电）。 */
    private static JsonObject radioData;

    /** 部署电影数据里的 CMDCam 场景名（空=本次部署无场景，HUD 播完即落位）。 */
    private static String pendingScene = "";

    /** 待落位：HUD 电影播完且（有场景时）CMDCam 场景也播完后发 DeployLandC2S。 */
    private static boolean landingArmed = false;
    /** CMDCam 场景是否已开始播放过（短场景可能在 HUD 结束前就播完，需记录）。 */
    private static boolean sceneSeen = false;
    /** HUD 播完时刻（用于场景未启动/未结束时的安全兜底）。 */
    private static long landWaitStart = 0;
    /** 安全兜底：HUD 播完后若场景始终未启动/未结束，最多再等这么久即落位。 */
    private static final long LAND_SAFETY_MS = 20_000L;

    private CinematicController() {}

    public static boolean active() {
        return data != null;
    }

    static boolean ownsChatArea() {
        return active() && !(Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.ChatScreen);
    }

    static void reset() {
        data = null;
        radioData = null;
        pendingScene = "";
        landingArmed = false;
        sceneSeen = false;
    }

    public static void start(JsonObject payload) {
        data = payload;
        startMs = System.currentTimeMillis();
        pendingScene = payload == null ? "" : str(payload, "cmdcamScene");
        landingArmed = false;
        sceneSeen = false;
        // 入场无线电数据暂存：动画播完后由 RadioPlayer 播放（客户端 action bar 打字机）
        radioData =
                payload != null && payload.has("radio") && payload.get("radio").isJsonObject()
                        ? payload.getAsJsonObject("radio")
                        : null;
        // 音乐传递（高→低）：启动程序指定音乐 > 职业音乐 > 阵营音乐；均未配置则静默跳过
        ClientAudio.playEntrance(resolveMusic(payload));
    }

    /**
     * 客户端每 tick 调用：跟踪 CMDCam 场景播放状态，HUD 与场景全部播完后触发落位。
     * 场景与 HUD 由服务端同一时刻下发，若场景未配置，HUD 播完即落位。
     */
    public static void tickLanding() {
        boolean playing = CamSceneClient.playing();
        if (playing) {
            sceneSeen = true;
        }
        if (!landingArmed) {
            return;
        }
        if (pendingScene.isBlank()) {
            return; // 无场景：HUD 结束分支已直接落位
        }
        long now = System.currentTimeMillis();
        // 场景已开始并已结束 → 落位；场景始终未开始/未结束（缺失/异常）→ 安全兜底落位
        if ((sceneSeen && !playing) || now - landWaitStart > LAND_SAFETY_MS) {
            landNow();
        }
    }

    /** 全部动画播完 → 通知服务端落位（移动玩家到部署点 + 设置生存）。 */
    private static void landNow() {
        landingArmed = false;
        // 确保落位后 HUD 恢复（防 CMDCam 场景结束恢复值异常导致 HUD 持续隐藏）
        net.minecraft.client.Minecraft.getInstance().options.hideGui = false;
        com.ccnrcom.rp.network.RpChannels.sendToServer(new com.ccnrcom.rp.network.RpPackets.DeployLandC2S());
    }

    /** 按优先级取第一个非空的音乐路径（payload 为 null 时全部为空）。 */
    private static String resolveMusic(JsonObject payload) {
        String launcher = ClientAudio.launcherMusic();
        if (!launcher.isBlank()) {
            return launcher;
        }
        if (payload != null) {
            String prof = str(payload, "music");
            if (!prof.isBlank()) {
                return prof;
            }
            return str(payload, "factionMusic");
        }
        return "";
    }

    private static long t() {
        return System.currentTimeMillis() - startMs;
    }

    // ---------- 文本 ----------

    private static String titleText() {
        return str(data, "professionName");
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    /** 打字进度：第 start 毫秒开始，逐字填充。 */
    private static int typedCount(String text, long start, long now) {
        if (now < start) {
            return 0;
        }
        if (text == null) {
            return 0;
        }
        return Math.max(0, Math.min(text.length(), (int) ((now - start) / T_TYPE_MS)));
    }

    // ---------- 渲染 ----------

    public static void render(GuiGraphics g, int w, int h) {
        if (data == null) {
            return;
        }
        long now = t();
        String title = titleText();
        String description =
                str(data, "background").replace('\n', ' ').replace('\r', ' ').strip();
        if (description.isEmpty()) description = str(data, "factionName");
        int lineWidth = Math.min(w - 24, 336);
        var font = Minecraft.getInstance().font;
        title = RpTheme.clip(font, title, (int) (lineWidth / 1.25f));
        description = RpTheme.clip(font, description, (int) (lineWidth / 0.9f));
        long detailStart = T_ICON_HOLD + (long) title.length() * T_TYPE_MS + T_LINE_GAP;
        long typeEnd = detailStart + (long) description.length() * T_TYPE_MS;
        long fadeStart = Math.max(2400L, typeEnd) + T_TEXT_WAIT;
        long textEnd = fadeStart + T_TEXT_FADE;
        float textA = Math.min(1f, (textEnd - now) / (float) T_TEXT_FADE);
        if (now >= textEnd) {
            // HUD 电影播完：有 CMDCam 场景则等场景播完再落位；无场景立即落位
            landingArmed = true;
            landWaitStart = System.currentTimeMillis();
            if (pendingScene.isBlank()) {
                landNow();
            }
            data = null;
            // 入场无线电：动画播完后 action bar 打字机逐句播放（职业/阵营配置）
            RadioPlayer.start(radioData);
            radioData = null;
            return;
        }
        int ta = (int) (textA * 255f);
        // 玩家主动输入时让出聊天区，播报时钟继续推进，不阻塞落位和无线电。
        if (ta < 4 || !ownsChatArea()) return;
        // 参考示意图，徽章中心位于画面高度 70% 处。小窗口为底部原版 HUD 留出空间。
        int cx = w / 2;
        int radius = Math.max(16, Math.min(56, Math.round(h * 0.064f)));
        int cy = Math.min(Math.round(h * 0.70f), h - 54 - radius - 40);
        String icon = MonoBadge.resolve(str(data, "factionId"), str(data, "icon"));
        RpIcons.bigBadge(g, cx, cy, radius, icon, tier(), ta, now);
        long reveal = Minecraft.getInstance().options.screenEffectScale().get() <= 0.0 ? textEnd : now;
        int titleY = cy + radius + Math.max(6, Math.min(16, h / 40));
        int detailY = Math.min(h - 60, titleY + Math.max(17, Math.min(36, h / 16)));
        centeredLine(g, title, cx, titleY, 1.25f, ta, T_ICON_HOLD, reveal);
        centeredLine(g, description, cx, detailY, 0.9f, ta, detailStart, reveal);
    }

    private static void centeredLine(
            GuiGraphics g, String line, int cx, int y, float scale, int alpha, long start, long now) {
        int count = typedCount(line, start, now);
        if (count == 0) return;
        if (Character.isHighSurrogate(line.charAt(count - 1))) count--;
        // 按完整行宽定位，打字时文字不会横向漂移。
        int x = cx - Math.round(Minecraft.getInstance().font.width(line) * scale / 2f);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        drawText(g, line.substring(0, count), 0, RpTheme.alphaBlend(RpTheme.TEXT_PRIMARY, alpha));
        g.pose().popPose();
    }

    /** 在明亮地形上用细描边保证可读性，不铺底色。 */
    private static void drawText(GuiGraphics g, String text, int x, int color) {
        Minecraft.getInstance()
                .font
                .drawInBatch8xOutline(
                        Component.literal(text).getVisualOrderText(),
                        x,
                        0,
                        color,
                        color & 0xFF000000,
                        g.pose().last().pose(),
                        g.bufferSource(),
                        net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }

    private static int tier() {
        try {
            return data.has("tier") ? Math.max(1, Math.min(3, data.get("tier").getAsInt())) : 2;
        } catch (Exception e) {
            return 2;
        }
    }
}
