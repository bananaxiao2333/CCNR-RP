/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class FirearmPolicyTest {
    @Test
    void permitsOnlyAdministrativeSecurityAndRaiderIds() {
        for (String id : List.of("admin_hq", "qdf", "raiders")) {
            assertTrue(FirearmPolicy.allowed(id), id);
        }
        for (String id : List.of("operations", "information", "engineering", "QDF", "admin", "raiders ", "")) {
            assertFalse(FirearmPolicy.allowed(id), id);
        }
        assertFalse(FirearmPolicy.allowed(null));
    }
}
