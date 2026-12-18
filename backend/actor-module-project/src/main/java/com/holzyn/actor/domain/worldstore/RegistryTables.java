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
 * Catalog-owned table inventory (20 tables across 6 active schemas).
 *
 * <p>The list exists because the startup structure validator compares entity mappings with the live
 * catalog database and creates whatever it believes is missing. Without this whitelist it would
 * recreate world tables inside the catalog and mix the two stores, which split storage must never
 * allow.</p>
 *
 * <p>Schema-qualified names are the working form. {@code RegistryTablesContractTest} walks
 * {@code db/migration/registry/*} and asserts this list table by table, so a new table has to be
 * added on both sides.</p>
 *
 */
public final class RegistryTables {

    /**
     * Catalog tables: 12 mirrored into every world database and 8 catalog-only.
     *
     * <p>Kept separate from {@link MirrorTables#ENTRIES} on purpose: the mirror list answers what has
     * to be synchronized, this list answers what the catalog owns. Observation and metadata tables
     * are catalog-only and are never mirrored; they split by {@code project_id} instead.</p>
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
            "sys.usage_archive",
            "sys.usage_archive_cursor",
            "ops.ai_call_log",
            "ops.test_usage_log",
            "ops.dev_audit",
            "ops.dev_param",
            "act.emotion_anchor",
            "per.growth_stage_constraint",
            "per.growth_stage_gate",
            "soc.dialogue_config",
            "soc.talk_player_profile",
            "sct.worldgen_workflow");

    /** Membership view over the lowercase qualified names. */
    public static final Set<String> SET = Set.copyOf(ALL);

    /** Bare table names, for call sites that only ever see an unqualified name. */
    public static final Set<String> NAMES = ALL.stream()
            .map(t -> t.substring(t.indexOf('.') + 1))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private RegistryTables() {
    }

    /** Whether the catalog database owns this table. Accepts a qualified name and ignores case. */
    public static boolean isRegistryTable(String table) {
        if (table == null) {
            return false;
        }
        String lower = table.toLowerCase(Locale.ROOT);
        return SET.contains(lower) || NAMES.contains(lower);
    }
}
