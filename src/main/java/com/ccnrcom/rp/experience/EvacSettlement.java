/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.experience;

import com.ccnrcom.rp.experience.XpChangeList.XpChange;
import java.util.List;

/**
 * 疏散结算的纯逻辑部分（无 MC import，可脱机单测）。
 *
 * <p>保留已有记分，按标题合并疏散分，再由服务端结算整份列表。
 */
public final class EvacSettlement {

    /** 保持与历史条目和手动记分不同的合并键。 */
    public static final String RULE_PREFIX = "evac:";

    private EvacSettlement() {}

    /** 疏散条目的 ruleId（同标题即同一条，重复疏散相加）。 */
    public static String ruleId(String title) {
        return RULE_PREFIX + (title == null ? "" : title);
    }

    /**
     * 把疏散分并入待结算列表：返回新列表（既有条目原样保留、顺序不变，疏散条目追加或按 ruleId 合并）。
     *
     * @param pending 该用户当前的待结算列表（不可变，返回新列表）
     * @param title   疏散分标题（同时作为合并键与 HUD 显示文案；调用方需保证非空）
     * @param xp      疏散分（可为负，但疏散语义上只应给正分）
     */
    public static List<XpChange> apply(List<XpChange> pending, String title, long xp) {
        return XpChangeList.add(pending == null ? List.of() : pending, ruleId(title), title, xp);
    }
}
