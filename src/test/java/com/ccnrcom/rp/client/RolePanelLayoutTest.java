/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RolePanelLayoutTest {
    @Test
    void threeColumnsAndActionsStayInBounds() {
        for (int w : new int[] {320, 427, 560, 800, 960, 1280, 2560})
            for (int h = 240; h <= 1440; h += 4) {
                var l = RolePanelLayout.fit(w, h);
                assertTrue((l.x() + l.width()) * l.scale() <= w && l.bottom() * l.scale() <= h);
                assertTrue(l.capacity(0) >= 6 && l.capacity(2) >= 3);
                for (int c = 0; c < 3; c++) {
                    int[] first = l.row(c, 0, true), last = l.row(c, l.capacity(c) - 1, true);
                    assertTrue(first[0] >= l.x() && last[3] <= l.end(c));
                    assertTrue(first[2] - first[0] >= 100);
                    if (c < 2) assertTrue(l.right(c) < l.left(c + 1));
                }
                assertTrue(l.end(2) < l.button(2)[1]);
                assertTrue(l.button(1)[2] < l.button(2)[0]);
                assertTrue(l.button(3)[2] < l.button(0)[0]);
                assertEquals(l.right(2), l.button(2)[2]);
            }
    }

    @Test
    void equipmentAndProfileDoNotOverlap() {
        for (int h : new int[] {240, 350, 390, 450, 720}) {
            var l = RolePanelLayout.fit(640, h);
            assertTrue(l.top(2) + l.summaryHeight() <= l.end(2));
            assertTrue(l.button(1)[0] >= l.left(2));
            assertTrue(l.button(2)[2] <= l.right(2));
        }
    }

    @Test
    void scrollbarsOnlyTakeSpaceFromTheirOwnColumn() {
        var l = RolePanelLayout.fit(800, 450);
        for (int c = 0; c < 3; c++) {
            int[] first = l.row(c, 0, true);
            assertEquals(l.right(c) - 8, first[2]);
            assertEquals(l.right(c), l.row(c, 0, false)[2]);
            assertTrue(first[3] < l.row(c, 1, true)[1]);
        }
    }
}
