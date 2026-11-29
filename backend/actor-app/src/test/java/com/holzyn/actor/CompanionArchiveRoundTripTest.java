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

package com.holzyn.actor;

import com.holzyn.actor.domain.companion.archive.CompanionArchiveFormat;
import com.holzyn.actor.domain.companion.archive.CompanionArchiveService;
import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionState;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.repository.CompanionMessageRepository;
import com.holzyn.actor.domain.companion.repository.CompanionProfileRepository;
import com.holzyn.actor.domain.companion.repository.CompanionStateRepository;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.domain.worldstore.ArchiveImportService;
import com.holzyn.actor.shared.dto.CompanionDraft;
import com.holzyn.actor.support.archive.ArchiveImportReport;
import com.holzyn.actor.support.archive.ArchivePackage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 陪伴档案往返验证（真实 JPA + 真实迁移，不用 mock）。
 *
 * <p><b>为什么单测不够</b>：组件测试断言的是"我调用了哪个仓储方法"，而这条链路真正会坏的地方
 * 都在 mock 之外——H2 的实际列宽/唯一约束、Flyway 建出来的 `cmp` 结构、JPA 的 identity 生成、
 * 以及跨模块 Bean 是否真的把内容导入器收集起来。这些都是"单测全绿但功能不通"的典型盲区。</p>
 *
 * <p><b>它验证什么</b>：导出 → 统一入口识别 → 冲突不写库 → 另存为新角色 → 逐字段对齐
 * （对话顺序、亲密度、记忆、人设）→ 导入后还能继续说话。</p>
 *
 * <p>隔离纪律与冒烟测试一致：数据目录/目录库全部落在 {@code target/} 下，随机端口，不碰真实数据。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "HOLOZYN_ACTOR_DATA_DIR=target/companion-archive-it-data",
                "holzyn.actor.data-dir=target/companion-archive-it-data",
                "HOLOZYN_ACTOR_UPLOAD_DIR=target/companion-archive-it-uploads",
                "holzyn.actor.upload-dir=target/companion-archive-it-uploads",
                "spring.datasource.url=jdbc:h2:file:target/companion-archive-it-data/holzyn-registry;"
                        + "MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;LOCK_TIMEOUT=10000",
                "holzyn.actor.h2.tcp-enabled=false",
                "holzyn.actor.demo-world.seed-enabled=false"
        })
class CompanionArchiveRoundTripTest {

    @Autowired
    private CompanionProfileService profiles;

    @Autowired
    private CompanionMessageService messages;

    @Autowired
    private CompanionMemoryService memories;

    @Autowired
    private CompanionBondService bondService;

    @Autowired
    private CompanionArchiveService archive;

    @Autowired
    private ArchiveImportService archiveImport;

    @Autowired
    private CompanionProfileRepository profileRepository;

    @Autowired
    private CompanionMessageRepository messageRepository;

    @Autowired
    private CompanionStateRepository stateRepository;

    @TempDir
    Path temp;

    @Test
    @DisplayName("导出 → 识别 → 冲突不写库 → 另存为新角色 → 逐字段对齐 → 继续对话")
    void roundTripKeepsConversationAndRelationship() throws Exception {
        // 数据目录 target/companion-archive-it-data 跨轮保留，而建角色现在有同名守卫（D11）：
        // 名字带上本轮时间后缀，同一台机器重复跑也不会自己撞自己；断言比对的是同一个变量。
        String name = "小鲸-" + System.currentTimeMillis();
        CompanionProfile source = profiles.create(new CompanionDraft(null, name, "你", null, "jingjing",
                "{\"identity\":\"鲸\"}", "她住在海边", "Asia/Shanghai"));
        LocalDateTime now = LocalDateTime.now();
        CompanionThread thread = messages.ensureThread(source.getId(), LocalDate.now(), now);
        messages.appendUser(source.getId(), thread, "今天好累", now);
        messages.appendCompanion(source.getId(), thread, "那就早点睡\n我把灯留着", "[]", false, null,
                "70:happy", now);
        memories.remember(source.getId(), com.holzyn.actor.domain.companion.entity.CompanionMemory.KIND_ABOUT_USER,
                "他今天很累", 4, "chat");
        // 关系数值住在 cmp.companion_bond（状态行只留心情/精力/相位）。
        bondService.restoreIntimacy(source.getId(), 42, System.currentTimeMillis());

        // 1) 导出到目录并打成真实 zip（走与线上相同的容器工具）
        CompanionArchiveService.ExportResult exported = archive.exportToDirectory(source.getId(), temp);
        assertEquals(2L, exported.counts().get("messages"));
        assertTrue(java.nio.file.Files.isRegularFile(temp.resolve(CompanionArchiveFormat.DIR)
                .resolve(CompanionArchiveFormat.PROFILE_FILE)));
        byte[] zip;
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            ArchivePackage.zipDirectory(temp, buffer);
            zip = buffer.toByteArray();
        }

        // 2) 统一导入入口：按包内清单识别成陪伴档案；本机已有同一身份 → CONFLICT 且不写库
        ArchiveImportService.ImportOutcome conflict = archiveImport.importPackage(
                () -> new ByteArrayInputStream(zip), name + ".holzyn", 1L);
        assertEquals("companion", conflict.kind());
        assertEquals(1, conflict.reports().size());
        assertEquals(ArchiveImportReport.Status.CONFLICT, conflict.reports().get(0).status());
        assertEquals(source.getId(), conflict.reports().get(0).targetId());

        // 3) 另存为新角色：身份必须换新，原角色不受影响
        CompanionArchiveService.ImportResult copy = archive.importFrom(temp,
                CompanionArchiveService.ImportMode.NEW);
        assertEquals(CompanionArchiveService.ImportStatus.IMPORTED, copy.status());
        assertNotEquals(source.getCompanionUid(), copy.companionUid());
        assertNotEquals(source.getId(), copy.companionId());

        CompanionProfile copied = profileRepository.findById(copy.companionId()).orElseThrow();
        assertEquals(name, copied.getName());
        assertEquals("你", copied.getCallSign());
        assertEquals("她住在海边", copied.getSystemPrompt());
        assertEquals(source.getPersonaJson(), copied.getPersonaJson());
        assertEquals(null, copied.getProjectId(), "跨设备导入后回到陪伴空间，不挂在导出机的世界 id 上");

        // 4) 对话逐条一致（顺序、方向、正文）
        List<CompanionMessage> sourceMessages = messageRepository.findByCompanionIdOrderByIdAsc(source.getId());
        List<CompanionMessage> copiedMessages = messageRepository.findByCompanionIdOrderByIdAsc(copy.companionId());
        assertEquals(sourceMessages.size(), copiedMessages.size());
        for (int i = 0; i < sourceMessages.size(); i++) {
            assertEquals(sourceMessages.get(i).getRole(), copiedMessages.get(i).getRole());
            assertEquals(sourceMessages.get(i).getContent(), copiedMessages.get(i).getContent());
        }

        // 5) 关系与记忆跟着走
        assertEquals(42, bondService.snapshot(copy.companionId()).intimacy(), "亲密度必须无损");
        assertEquals(1, memories.count(copy.companionId()));
        assertTrue(memories.recent(copy.companionId()).stream()
                .anyMatch(m -> "他今天很累".equals(m.getContent())));

        // 6) 导入后能接着聊（同一份库、同一个她）
        CompanionThread nextThread = messages.ensureThread(copy.companionId(), LocalDate.now(), LocalDateTime.now());
        assertNotNull(nextThread);
        messages.appendUser(copy.companionId(), nextThread, "我回来了", LocalDateTime.now());
        assertEquals(3, messageRepository.findByCompanionIdOrderByIdAsc(copy.companionId()).size(),
                "导入的历史 + 新说的一句应落在同一个角色名下");
        assertFalse(messageRepository.findByCompanionIdOrderByIdAsc(copy.companionId()).isEmpty());
    }
}
