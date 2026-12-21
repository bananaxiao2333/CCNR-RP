/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

/** 三栏使用同一套逻辑坐标。仅在极高 GUI 缩放下统一缩小。 */
record RolePanelLayout(float scale, int x, int y, int width, int height) {
    static RolePanelLayout fit(int w, int h) {
        float scale = Math.min(1f, Math.min(w / 560f, h / 350f));
        int logicalW = Math.round(w / scale), logicalH = Math.round(h / scale);
        int width = Math.min(1040, logicalW - 32), height = Math.min(560, logicalH - 30);
        return new RolePanelLayout(scale, (logicalW - width) / 2, (logicalH - height) / 2, width, height);
    }

    int left(int column) {
        return switch (column) {
            case 0 -> x + 12;
            case 1 -> x + width * 24 / 100 + 6;
            default -> x + width * 53 / 100 + 6;
        };
    }

    int right(int column) {
        return column == 2 ? x + width - 12 : left(column + 1) - 12;
    }

    int bottom() {
        return y + height;
    }

    int summaryHeight() {
        return height - 85;
    }

    int top(int column) {
        return y + 36;
    }

    int[] filter(int index) {
        int step = (right(2) - left(2) + 3) / 5;
        int start = left(2) + step * index;
        return new int[] {start, top(2) - 24, index == 4 ? right(2) : start + step - 3, top(2) - 4};
    }

    int end(int column) {
        return bottom() - (column == 2 ? 46 : 14);
    }

    int stride(int column) {
        return switch (column) {
            case 0 -> Math.min(44, (end(0) - top(0)) / 6);
            case 1 -> height < 390 ? 46 : 58;
            default -> height < 390 ? 22 : 26;
        };
    }

    int capacity(int column) {
        return Math.max(1, (end(column) - top(column)) / stride(column));
    }

    int[] row(int column, int index, boolean scrollbar) {
        int rowY = top(column) + index * stride(column);
        return new int[] {
            left(column), rowY, right(column) - (scrollbar ? 8 : 0), rowY + stride(column) - (column == 2 ? 2 : 5)
        };
    }

    int[] button(int index) {
        if (index == 0 || index == 3 || index == 4 || index == 5 || index == 6) {
            int right = right(2) - (index == 0 ? 0 : index == 3 ? 61 : index == 4 ? 122 : index == 5 ? 183 : 244);
            return new int[] {right - 55, y + 7, right, y + 27};
        }
        int split = left(2) + (right(2) - left(2)) * 38 / 100;
        return new int[] {
            index == 1 ? left(2) : split + 4, bottom() - 36, index == 1 ? split - 4 : right(2), bottom() - 11
        };
    }
}
