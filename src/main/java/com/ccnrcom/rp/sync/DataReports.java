/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.sync;

import com.ccnrcom.rp.CCNRRPMod;
import java.util.function.Consumer;

/** 服务端存档中的事件与结算记录。 */
public final class DataReports {

    private DataReports() {}

    /** 上报一条对局事件（无附加字段）。 */
    public static void event(String kind, String summary) {
        event(kind, summary, null);
    }

    /**
     * 上报一条对局事件。
     *
     * @param kind    见 {@link EventKinds}
     * @param summary 面板事件流里显示的一行（由调用方拼，因为它才知道玩家名）
     * @param fill    填充 actor/target/definitionId/payload 等（可为 null）
     */
    public static void event(String kind, String summary, Consumer<EventPayload> fill) {
        DataLink data = CCNRRPMod.data;
        if (data == null) {
            return;
        }
        data.recordEvent(kind, summary, fill);
    }

    /**
     * 上报一次玩家结算（**不含 protobuf**，理由同上）。
     *
     * @param draft 由调用方填好的纯数据草稿；{@code serverId}/{@code matchId}/{@code requestId}
     *              由 {@link DataLink} 统一盖章
     * @param onAck 确认回调（主线程），收到即表示「数据服务已确认，可以刷新界面了」；可为 null
     */
    public static void settlement(SettlementDraft draft, Runnable onAck) {
        DataLink data = CCNRRPMod.data;
        if (data == null) {
            return;
        }
        data.recordSettlement(draft, onAck);
    }

    public static RemoteProfiles.Snapshot confirmedProfile(String uuid) {
        var users = CCNRRPMod.users;
        return users == null ? null : new RemoteProfiles.Snapshot(users.userXp(uuid), users.level(uuid));
    }

    public static boolean profileKnown(String uuid) {
        return CCNRRPMod.users != null;
    }
}
