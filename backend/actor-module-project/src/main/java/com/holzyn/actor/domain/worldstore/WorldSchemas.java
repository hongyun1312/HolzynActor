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

package com.holzyn.actor.domain.worldstore;

import java.util.List;

/**
 * 世界库的 10 个 schema 与迁移位置（R5 施工图 §5.1、ADR-0006）。
 *
 * <p><b>为什么集中成常量</b>：R5 起世界库不再是一个 Flyway 实例扫一个目录，而是
 * <b>每个 schema 一个实例</b>（各自 {@code flyway_history_<schema>} 历史表）。schema 名、
 * 迁移目录、历史表名必须三处一致，散在代码里改一处漏两处就会得到「表建在 PUBLIC、
 * 迁移记在 act」这种只在真实启动时炸的错。这里定义一次，工厂、守卫测试、诊断端点都读它。</p>
 *
 * <p><b>顺序</b>：按字母序即可——10 个 schema 之间<b>没有跨 schema 外键</b>
 * （设计文档 §7.4：跨模块禁止 FK，只用 identity_code 逻辑引用），因此建库顺序不影响结果；
 * 固定顺序只是为了让日志与失败诊断可比对。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
public final class WorldSchemas {

    /** 世界库全部 schema（10 个，见 ADR-0006） */
    public static final List<String> ALL = List.of("act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** 世界格式版本：R5 基线 v2 的世界才是可挂载世界（manifest.worldFormat） */
    public static final String CURRENT_WORLD_FORMAT = "2";

    private WorldSchemas() {
    }

    /**
     * 某 schema 的迁移脚本位置。
     *
     * @param schema schema 名
     *
     * @return Flyway location（classpath）
     */
    public static String location(String schema) {
        return "classpath:db/migration/world/" + schema;
    }

    /**
     * 某 schema 的 Flyway 历史表名。
     *
     * @param schema schema 名
     *
     * @return 历史表名（{@code flyway_history_<schema>}）
     */
    public static String historyTable(String schema) {
        return "flyway_history_" + schema;
    }

    /**
     * 是否是已知 schema。
     *
     * @param schema 待检查名
     *
     * @return true = 属于 10 个世界库 schema
     */
    public static boolean isKnown(String schema) {
        return ALL.contains(schema);
    }
}
