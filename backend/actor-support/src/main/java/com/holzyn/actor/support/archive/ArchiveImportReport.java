/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.support.archive;

import java.util.Map;

/**
 * 一块内容的导入结果（容器把每个内容块的结果汇总给前端）。
 *
 * <p><b>为什么冲突要作为结果而不是异常</b>：跨设备导入同一角色时，"本机已经有她"不是错误，
 * 而是一个需要用户决定的岔路（覆盖 / 另存为新角色）。用异常表达会让前端只能看到一条红字，
 * 拿不到"冲突对象是谁、id 是多少"，也就没法弹选择框。因此冲突以 {@link Status#CONFLICT}
 * 的结果返回，由界面询问后再带模式重试。</p>
 *
 * <p>所属构件：actor-support（技术支撑，无业务语义）</p>
 *
 * @param kind     内容类型
 * @param status   结果状态
 * @param label    展示名（角色名 / 世界名）
 * @param targetId 本机落库后的主键（导入成功时；冲突时是已存在的那个主键）
 * @param detail   面向用户的一句话说明
 * @param counts   实际写入的行数（导入成功时；冲突/跳过时为空）
 */
public record ArchiveImportReport(String kind, Status status, String label, Long targetId,
                                  String detail, Map<String, Long> counts) {

    /** 导入状态 */
    public enum Status {

        /** 已写入本机 */
        IMPORTED,

        /** 本机已存在同一对象，等待用户选择覆盖还是另存 */
        CONFLICT,

        /** 跳过（内容缺失、类型不认识等；detail 说明原因） */
        SKIPPED
    }

    /**
     * 导入成功。
     *
     * @param kind     内容类型
     *
     * @param label    展示名
     *
     * @param targetId 本机主键
     *
     * @param detail   说明
     *
     * @param counts   写入行数
     *
     * @return 结果
     */
    public static ArchiveImportReport imported(String kind, String label, Long targetId, String detail,
                                               Map<String, Long> counts) {
        return new ArchiveImportReport(kind, Status.IMPORTED, label, targetId, detail, counts);
    }

    /**
     * 冲突（库内已有同一对象）。
     *
     * @param kind        内容类型
     *
     * @param label       展示名
     *
     * @param existingId  已存在的本机主键
     *
     * @param detail      说明
     *
     * @return 结果
     */
    public static ArchiveImportReport conflict(String kind, String label, Long existingId, String detail) {
        return new ArchiveImportReport(kind, Status.CONFLICT, label, existingId, detail, Map.of());
    }

    /**
     * 跳过。
     *
     * @param kind   内容类型
     *
     * @param label  展示名（可空）
     *
     * @param detail 原因
     *
     * @return 结果
     */
    public static ArchiveImportReport skipped(String kind, String label, String detail) {
        return new ArchiveImportReport(kind, Status.SKIPPED, label, null, detail, Map.of());
    }
}
