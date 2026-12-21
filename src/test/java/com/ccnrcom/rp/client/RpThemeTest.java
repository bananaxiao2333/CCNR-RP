/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 黑白主题的颜色、透明度和文本对比度约束。 */
class RpThemeTest {

    /** 收集 RpTheme 的全部 public static final int 颜色令牌（几何常量是 float，故 int 即颜色）。 */
    private static Map<String, Integer> tokens() throws IllegalAccessException {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Field f : RpTheme.class.getDeclaredFields()) {
            int m = f.getModifiers();
            if (Modifier.isPublic(m) && Modifier.isStatic(m) && Modifier.isFinal(m) && f.getType() == int.class) {
                out.put(f.getName(), (Integer) f.get(null));
            }
        }
        return out;
    }

    private static int r(int argb) {
        return (argb >>> 16) & 0xFF;
    }

    private static int g(int argb) {
        return (argb >>> 8) & 0xFF;
    }

    private static int b(int argb) {
        return argb & 0xFF;
    }

    private static int alpha(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    /** WCAG 相对亮度（0..1）。 */
    private static double linear(double value) {
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static double luminance(int argb) {
        double r = r(argb) / 255.0;
        double g = g(argb) / 255.0;
        double b = b(argb) / 255.0;
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b);
    }

    private static double contrast(int fg, int bg) {
        double l1 = luminance(fg);
        double l2 = luminance(bg);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    @Test
    void paletteOnlyUsesGrayAndWarmGold() throws Exception {
        for (Map.Entry<String, Integer> e : tokens().entrySet()) {
            int v = e.getValue();
            if (java.util.Set.of(0xFFE7C37D, 0xFF493D28, 0xFF55452D, 0xFF746348).contains(v)) continue;
            assertEquals(r(v), g(v), e.getKey());
            assertEquals(g(v), b(v), e.getKey());
        }
        assertEquals(255, alpha(RpTheme.SURFACE_SCREEN));
        assertTrue(alpha(RpTheme.OVERLAY) >= 230 && alpha(RpTheme.OVERLAY) <= 240);
        assertTrue(RpTheme.RADIUS_MEDIUM > 0 && RpTheme.RADIUS_LARGE > RpTheme.RADIUS_MEDIUM);
    }

    @Test
    void labelsRemainReadableOverLightAndDarkWorlds() {
        assertEquals(RpTheme.ACCENT_TEXT, RpTheme.popupRowText(true, false));
        assertEquals(RpTheme.TEXT_PRIMARY, RpTheme.popupRowText(false, false));
        assertTrue(luminance(RpTheme.ACCENT_TEXT) > luminance(RpTheme.ACCENT_FILL) + 0.5);
        for (int fill : new int[] {RpTheme.ACCENT_FILL, RpTheme.ACCENT_FILL_HOVER, RpTheme.RED_BG_HOVER}) {
            assertTrue(contrast(RpTheme.ACCENT_TEXT, fill) >= 4.5);
        }
        for (int bg : new int[] {RpTheme.OVERLAY, RpTheme.SURFACE_CARD, RpTheme.SURFACE_SCREEN}) {
            if (bg != RpTheme.SURFACE_SCREEN) assertTrue(alpha(bg) < 255);
            for (int world : new int[] {0, 255}) {
                int gray = (r(bg) * alpha(bg) + world * (255 - alpha(bg))) / 255;
                for (int ink : new int[] {
                    RpTheme.TEXT_PRIMARY, RpTheme.TEXT_SECONDARY, RpTheme.TEXT_DIM, RpTheme.RED, RpTheme.FRIENDLY
                }) {
                    assertTrue(contrast(ink, gray * 0x010101) >= 4.5, Integer.toHexString(ink));
                }
            }
        }
    }

    @Test
    void surfaceLadderKeepsPanelsTranslucentAndOverlayCardsOpaque() {
        // 浮层/HUD 卡片浮在世界之上，必须比半透明面板更不透明，否则背景会穿透干扰阅读。
        assertTrue(
                alpha(RpTheme.SURFACE_CARD) > alpha(RpTheme.PANEL_BG), "SURFACE_CARD（浮层实心卡片）必须比 PANEL_BG（面板半透明底）更不透明");
        assertTrue(alpha(RpTheme.SURFACE_CARD) > alpha(RpTheme.PANEL_BG_ALT));
        // 列表行悬停必须比常态更亮/更醒目
        assertTrue(luminance(RpTheme.PANEL_BG_ALT) > luminance(RpTheme.PANEL_BG), "列表行悬停底必须比常态底更亮");
        // 滚动条：可滚动时轨道比无溢出时更明显
        assertTrue(alpha(RpTheme.SCROLL_TRACK_ACTIVE) > alpha(RpTheme.SCROLL_TRACK), "可滚动时滚动条轨道必须比无溢出时更明显");
        // 内陷槽（进度条/输入域）要比卡片底更亮，才能读作「凹槽」
        assertTrue(luminance(RpTheme.SURFACE_INSET) > luminance(RpTheme.SURFACE_CARD), "内陷槽底必须比浮层卡片底更亮");
    }

    @Test
    void tierColorIsMonotonicAndClamped() {
        assertEquals(RpTheme.TEXT_PRIMARY, RpTheme.tierColor(1));
        assertEquals(RpTheme.TEXT_SECONDARY, RpTheme.tierColor(2));
        assertEquals(RpTheme.TEXT_DIM, RpTheme.tierColor(3));
        assertEquals(RpTheme.tierColor(1), RpTheme.tierColor(0), "越界等级必须钳制到 1 级");
        assertEquals(RpTheme.tierColor(1), RpTheme.tierColor(-5));
        assertEquals(RpTheme.tierColor(3), RpTheme.tierColor(9), "越界等级必须钳制到 3 级");
        assertTrue(luminance(RpTheme.tierColor(1)) > luminance(RpTheme.tierColor(2)));
        assertTrue(luminance(RpTheme.tierColor(2)) > luminance(RpTheme.tierColor(3)));
    }

    @Test
    void relationColorKeepsThreeStatesDistinct() {
        assertEquals(RpTheme.NEUTRAL, RpTheme.relationColor("neutral"));
        assertEquals(RpTheme.HOSTILE, RpTheme.relationColor("hostile"));
        assertEquals(RpTheme.FRIENDLY, RpTheme.relationColor("friendly"));
        assertEquals(RpTheme.NEUTRAL, RpTheme.relationColor(""), "空/未知关系按中立处理");
        assertEquals(RpTheme.NEUTRAL, RpTheme.relationColor(null));
        // 三态必须两两不同（关系图/关系页签/入场电影/击杀播报同源，见 docs/14 §6）
        assertNotEquals(RpTheme.NEUTRAL, RpTheme.HOSTILE);
        assertNotEquals(RpTheme.NEUTRAL, RpTheme.FRIENDLY);
        assertNotEquals(RpTheme.HOSTILE, RpTheme.FRIENDLY);
        assertEquals(RpTheme.HOSTILE, RpTheme.RED, "敌对标记，与红色警戒族同源");
    }

    @Test
    void statusColorFallsBackToObserving() {
        assertEquals(RpTheme.STATUS_ALIVE, RpTheme.statusColor("alive"));
        assertEquals(RpTheme.STATUS_DEAD, RpTheme.statusColor("dead"));
        assertEquals(RpTheme.STATUS_OBSERVING, RpTheme.statusColor("observing"));
        assertEquals(RpTheme.STATUS_OBSERVING, RpTheme.statusColor(null));
        assertEquals(RpTheme.STATUS_OBSERVING, RpTheme.statusColor("whatever"));
    }

    @Test
    void rowColorZebraAndHover() {
        assertEquals(RpTheme.PANEL_BG, RpTheme.rowColor(0, false));
        assertEquals(RpTheme.TRANSPARENT, RpTheme.rowColor(1, false));
        assertEquals(RpTheme.PANEL_BG, RpTheme.rowColor(2, false));
        assertEquals(RpTheme.PANEL_BG_ALT, RpTheme.rowColor(1, true), "悬停优先于斑马纹");
        assertEquals(RpTheme.PANEL_BG_ALT, RpTheme.rowColor(0, true));
        assertTrue(luminance(RpTheme.rowColor(0, true)) > luminance(RpTheme.rowColor(0, false)), "悬停行必须比常态行更亮");
    }

    @Test
    void alphaBlendKeepsRgbAndSetsAlpha() {
        assertEquals(0x80FF3B30, RpTheme.alphaBlend(0xFFFF3B30, 0x80));
        assertEquals(RpTheme.CYAN & 0xFFFFFF, RpTheme.alphaBlend(RpTheme.CYAN, 0x00) & 0xFFFFFF);
        assertEquals(0x00, alpha(RpTheme.alphaBlend(RpTheme.CYAN, 0x00)));
        for (int a = 0; a <= 255; a += 51) {
            assertEquals(a, alpha(RpTheme.alphaBlend(RpTheme.TEXT_DIM, a)));
            assertEquals(RpTheme.TEXT_DIM & 0xFFFFFF, RpTheme.alphaBlend(RpTheme.TEXT_DIM, a) & 0xFFFFFF);
        }
    }

    @Test
    void terminalLabelFormatting() {
        assertEquals("阵营", RpTheme.tag("阵营"));
        assertEquals("PROFILE", RpTheme.section("PROFILE"));
    }
}
