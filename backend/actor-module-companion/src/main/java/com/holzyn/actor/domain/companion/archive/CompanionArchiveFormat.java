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

package com.holzyn.actor.domain.companion.archive;

import com.holzyn.actor.support.archive.ArchivePackage;

/**
 * 陪伴档案包的格式常量（包内相对路径、内容版本、分页大小）。
 *
 * <p><b>为什么集中成常量</b>：导出、预览、导入三处必须读同一套文件名。散落成字面量时，
 * 改一处漏两处的症状是"导出的包能打开但导入说缺文件"——这种错只能靠人工比对包内容才能发现。</p>
 *
 * <p>所属模块：domain/companion（陪伴域）</p>
 */
public final class CompanionArchiveFormat {

    /** 内容块类型（写进 {@code package.json}） */
    public static final String CONTENT_KIND = ArchivePackage.KIND_COMPANION;

    /** 内容块格式版本（不兼容变更必须升版本并在导入处拒绝） */
    public static final String CONTENT_VERSION = "1.0";

    /** 包内目录名（同时也是清单里的 {@code path}） */
    public static final String DIR = "companion";

    /** 主档 */
    public static final String PROFILE_FILE = "profile.json";

    /** 作息 */
    public static final String SCHEDULE_FILE = "schedule.json";

    /** 状态 */
    public static final String STATE_FILE = "state.json";

    /** 线程 */
    public static final String THREADS_FILE = "threads.json";

    /** 消息（一行一条，便于大档案流式读写） */
    public static final String MESSAGES_FILE = "messages.jsonl";

    /** 长期记忆 */
    public static final String MEMORIES_FILE = "memories.json";

    /** 日记 */
    public static final String DIARIES_FILE = "diaries.json";

    /** 心情变更记录（一行一条） */
    public static final String MOOD_LOGS_FILE = "mood-logs.jsonl";

    /** 她自己的时间 */
    public static final String NOTES_FILE = "notes.json";

    /** 惦记与提醒 */
    public static final String COMMITMENTS_FILE = "commitments.json";

    /** 入场关系留档（只导出不导入） */
    public static final String WORLD_LINKS_FILE = "world-links.json";

    /** 导出分页大小（大档案按页读，避免一次把几十万条消息读进内存） */
    public static final int PAGE_SIZE = 500;

    private CompanionArchiveFormat() {
    }
}
