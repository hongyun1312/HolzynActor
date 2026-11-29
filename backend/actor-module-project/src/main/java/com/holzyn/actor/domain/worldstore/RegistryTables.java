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
import java.util.Locale;
import java.util.Set;

/**
 * 目录库自有表清单（29 张，分布在 7 个 schema）。
 *
 * <p><b>这个清单存在的唯一原因</b>：启动期的 {@code DatabaseStructureValidator} 会拿"实体映射"
 * 当期望结构去和"当前库"比对，并对缺失表执行 {@code CREATE TABLE}。切到目录库之后，
 * 它会把世界表当成"缺失"在目录库里建出来——目录库从此混进世界数据，而分档的意义
 * 就是这两个库永不混杂。因此它必须知道自己只应该校验这 29 张。</p>
 *
 * <p>R5 起表名带 schema（{@code sys.project}）：目录库也进了 10 schema 体系，
 * 校验器与建表逻辑都按限定名工作。清单与 {@code db/migration/registry/*} 的一致性由
 * {@code RegistryTablesContractTest} 守护（解析基线逐表比对），加表必须同时改两边。</p>
 *
 * <p><b>为什么陪伴的 6 张表在这里</b>：陪伴角色可以不属于任何世界（陪伴空间），
 * 把它放进世界库会让「同一个角色在两个世界是两条记录」——记忆、日记、心情随之各自分叉。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
public final class RegistryTables {

    /**
     * 目录库 31 张表（12 张会被镜像进世界库 + 19 张目录库独有）。
     *
     * <p>与 {@link MirrorTables#ENTRIES} 的 12 张刻意重复列出而不是简单拼接：镜像集合表达的是
     * "要同步哪些表"，本集合表达的是"目录库有哪些表"，两者关注点不同（观测/元数据表在目录库
     * 里但<b>不</b>镜像进世界库的只读副本——它们按 {@code project_id} 天然分流）。</p>
     */
    public static final List<String> ALL = List.of(
            "sys.sys_user",
            "sys.local_account",
            "sys.setting",
            "sys.model_provider",
            "sys.prompt_template",
            "sys.project",
            "sys.schema_meta",
            "sys.usage_log",
            "ops.ai_call_log",
            "ops.test_usage_log",
            "ops.dev_audit",
            "ops.dev_param",
            "act.emotion_anchor",
            "per.growth_stage_constraint",
            "per.growth_stage_gate",
            "soc.dialogue_config",
            "soc.talk_player_profile",
            "sct.worldgen_workflow",
            "cmp.companion",
            "cmp.companion_thread",
            "cmp.companion_message",
            "cmp.companion_state",
            "cmp.companion_schedule",
            "cmp.companion_memory",
            "cmp.companion_mood_log",
            "cmp.companion_diary",
            "cmp.companion_commitment",
            "cmp.companion_note",
            "cmp.companion_bond",
            "cmp.companion_bond_log",
            "cmp.companion_world_link");

    /** 集合视图（判成员用；小写限定名） */
    public static final Set<String> SET = Set.copyOf(ALL);

    /** 只取表名部分（不带 schema）的集合，供只拿到裸表名的旧调用点判定 */
    public static final Set<String> NAMES = ALL.stream()
            .map(t -> t.substring(t.indexOf('.') + 1))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private RegistryTables() {
    }

    /**
     * 是否目录库拥有的表。
     *
     * @param table 表名（可带 schema；大小写不敏感）
     *
     * @return true = 该表属于目录库
     */
    public static boolean isRegistryTable(String table) {
        if (table == null) {
            return false;
        }
        String lower = table.toLowerCase(Locale.ROOT);
        return SET.contains(lower) || NAMES.contains(lower);
    }
}
