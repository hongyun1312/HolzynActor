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
import java.util.stream.Collectors;

/**
 * 全局只读镜像表清单（12 张，{@code worlds/<uid>/world.mv.db} 内由目录库覆盖写入）。
 *
 * <p>为什么是这 12 张：这 12 张表是"世界库要独立可读"所必需的全局数据——实体映射在两边
 * 都存在，世界库缺了它们，任何一条按 {@code userId}/{@code projectId} 关联的查询都会在挂载后返回空。
 * 其余世界表都是世界自己的数据。</p>
 *
 * <p><b>R5 起两侧不同名</b>：世界库的表已改为 10 schema + 去 {@code actor_} 前缀
 * （{@code sys.setting} 而不是 {@code actor_setting}），目录库要保留数据所以仍是旧名
 * （A4 才在线迁移）。因此本清单从"字符串列表"升级为"旧名 → 世界库限定名"的映射：
 * 复制时读 {@code registryTable}、写 {@code worldTable}，两个名字显式成对出现，
 * 不再靠"两边同名"这个已经失效的假设。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
public final class MirrorTables {

    /**
     * 一张镜像表的两侧名字。
     *
     * <p>R5 起两侧都进了 10 schema 体系，名字<b>相同</b>（{@code sys.setting}）；保留"成对"这个形状
     * 是因为它表达的是"读目录库、写世界库"这两个不同的库，而不是"两个名字"——未来某一侧再改名时，
     * 这里仍然只需要改一个字段，不用去动同步循环。</p>
     *
     * @param registryTable 目录库限定名（{@code schema.table}）
     * @param worldTable    世界库限定名（{@code schema.table}，R5 基线 v2）
     */
    public record Entry(String registryTable, String worldTable) {
    }

    /** {@code sys.project}：世界库只镜像"自己那一行"，不是整表 */
    public static final Entry OWN_ROW = new Entry("sys.project", "sys.project");

    /**
     * 12 张镜像表（顺序即同步顺序：先全局字典/账户，再双性质配置，最后 project）。
     *
     * <p>顺序有实际意义：同步中途失败时，先写的字典类表至少是完整的，不会出现
     * "project 已有行、但它引用的 model_provider 还没有"的半截状态。</p>
     */
    public static final List<Entry> ENTRIES = List.of(
            new Entry("sys.sys_user", "sys.sys_user"),
            new Entry("sys.local_account", "sys.local_account"),
            new Entry("sys.setting", "sys.setting"),
            new Entry("act.emotion_anchor", "act.emotion_anchor"),
            new Entry("per.growth_stage_constraint", "per.growth_stage_constraint"),
            new Entry("per.growth_stage_gate", "per.growth_stage_gate"),
            new Entry("soc.dialogue_config", "soc.dialogue_config"),
            new Entry("soc.talk_player_profile", "soc.talk_player_profile"),
            new Entry("sct.worldgen_workflow", "sct.worldgen_workflow"),
            new Entry("sys.model_provider", "sys.model_provider"),
            new Entry("sys.prompt_template", "sys.prompt_template"),
            OWN_ROW);

    /** 目录库侧表名集合（写守卫按目录库表名判定；含裸表名以兼容 Hibernate 未限定的语句） */
    public static final Set<String> REGISTRY_NAMES = ENTRIES.stream()
            .flatMap(e -> java.util.stream.Stream.of(e.registryTable().toLowerCase(Locale.ROOT),
                    bareName(e.registryTable())))
            .collect(Collectors.toUnmodifiableSet());

    /** 镜像表数量（诊断端点用） */
    public static final int COUNT = ENTRIES.size();

    private MirrorTables() {
    }

    /** 去掉 schema 前缀 */
    private static String bareName(String qualified) {
        int dot = qualified.indexOf('.');
        return dot > 0 ? qualified.substring(dot + 1) : qualified;
    }

    /**
     * 是否镜像表（按目录库表名判定；大小写不敏感）。
     *
     * @param table 表名
     *
     * @return true = 该表在世界库内只读
     */
    public static boolean isMirror(String table) {
        return table != null && REGISTRY_NAMES.contains(table.toLowerCase(Locale.ROOT));
    }
}
