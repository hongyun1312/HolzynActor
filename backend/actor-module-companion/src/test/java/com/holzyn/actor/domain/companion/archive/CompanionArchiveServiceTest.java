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

import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.entity.CompanionCommitment;
import com.holzyn.actor.domain.companion.entity.CompanionDiary;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionMoodLog;
import com.holzyn.actor.domain.companion.entity.CompanionNote;
import com.holzyn.actor.domain.companion.entity.CompanionPresenceRecord;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionSchedule;
import com.holzyn.actor.domain.companion.entity.CompanionState;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.repository.CompanionCommitmentRepository;
import com.holzyn.actor.domain.companion.repository.CompanionDiaryRepository;
import com.holzyn.actor.domain.companion.repository.CompanionMemoryRepository;
import com.holzyn.actor.domain.companion.repository.CompanionMessageRepository;
import com.holzyn.actor.domain.companion.repository.CompanionMoodLogRepository;
import com.holzyn.actor.domain.companion.repository.CompanionNoteRepository;
import com.holzyn.actor.domain.companion.repository.CompanionPresenceRecordRepository;
import com.holzyn.actor.domain.companion.repository.CompanionProfileRepository;
import com.holzyn.actor.domain.companion.repository.CompanionScheduleRepository;
import com.holzyn.actor.domain.companion.repository.CompanionStateRepository;
import com.holzyn.actor.domain.companion.repository.CompanionThreadRepository;
import com.holzyn.actor.shared.port.PresenceClockPort;
import com.holzyn.actor.support.archive.ArchiveDescriptor;
import com.holzyn.actor.support.archive.ArchivePackage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 陪伴档案导出/导入单测：包结构、条目计数、冲突语义、主键重映射。
 *
 * <p>用"导出一次 → 拿同一目录导入"的往返验证包格式自洽，而不是分别断言两边的文件细节
 * ——后者会在格式调整时双双改绿，测不出"导出写坏了、导入正好也读坏了"。</p>
 */
class CompanionArchiveServiceTest {

    private static final long COMPANION_ID = 7L;
    private static final long SOURCE_THREAD_ID = 11L;
    private static final long SOURCE_MESSAGE_ID = 101L;
    private static final long SOURCE_SECOND_MESSAGE_ID = 102L;

    @TempDir
    Path temp;

    private CompanionProfileRepository profiles;
    private CompanionScheduleRepository schedules;
    private CompanionStateRepository states;
    private CompanionThreadRepository threads;
    private CompanionMessageRepository messages;
    private CompanionMemoryRepository memories;
    private CompanionDiaryRepository diaries;
    private CompanionMoodLogRepository moodLogs;
    private CompanionNoteRepository notes;
    private CompanionCommitmentRepository commitments;
    private CompanionPresenceRecordRepository worldLinks;
    private PresenceClockPort clock;
    private CompanionBondService bonds;

    @BeforeEach
    void setUp() {
        profiles = mock(CompanionProfileRepository.class);
        schedules = mock(CompanionScheduleRepository.class);
        states = mock(CompanionStateRepository.class);
        threads = mock(CompanionThreadRepository.class);
        messages = mock(CompanionMessageRepository.class);
        memories = mock(CompanionMemoryRepository.class);
        diaries = mock(CompanionDiaryRepository.class);
        moodLogs = mock(CompanionMoodLogRepository.class);
        notes = mock(CompanionNoteRepository.class);
        commitments = mock(CompanionCommitmentRepository.class);
        worldLinks = mock(CompanionPresenceRecordRepository.class);
        bonds = mock(CompanionBondService.class);
        clock = mock(PresenceClockPort.class);
        when(clock.nowEpochMilli()).thenReturn(1_000_000L);
        wireExportSource();
    }

    @Test
    @DisplayName("导出：包内清单声明 companion 内容块，主档/线程/消息/记忆/日记按行数落盘")
    void exportWritesDescriptorAndCounts() throws Exception {
        CompanionArchiveService service = newService();
        CompanionArchiveService.ExportResult result = service.exportToDirectory(COMPANION_ID, temp);

        assertEquals("小鲸", result.name());
        assertEquals(1L, result.counts().get("threads"));
        assertEquals(2L, result.counts().get("messages"));
        assertEquals(1L, result.counts().get("memories"));
        assertEquals(1L, result.counts().get("diaries"));
        assertEquals(1L, result.counts().get("moodLogs"));
        assertEquals(1L, result.counts().get("notes"));
        assertEquals(1L, result.counts().get("commitments"));

        assertTrue(Files.isRegularFile(temp.resolve(CompanionArchiveFormat.DIR)
                .resolve(CompanionArchiveFormat.PROFILE_FILE)));
        assertTrue(Files.isRegularFile(temp.resolve(CompanionArchiveFormat.DIR)
                .resolve(CompanionArchiveFormat.MESSAGES_FILE)));

        ArchiveDescriptor descriptor = ArchivePackage.readDescriptor(temp);
        assertNotNull(descriptor);
        assertTrue(descriptor.has(CompanionArchiveFormat.CONTENT_KIND));
        assertEquals("小鲸", descriptor.find(CompanionArchiveFormat.CONTENT_KIND).orElseThrow().label());
    }

    @Test
    @DisplayName("预览：读包内主档与条目数；本机没有她时 existingCompanionId 为空")
    void previewReadsPackage() throws Exception {
        CompanionArchiveService exporter = newService();
        exporter.exportToDirectory(COMPANION_ID, temp);

        CompanionArchiveService importer = newService();
        when(profiles.findByCompanionUid("uid-1")).thenReturn(Optional.empty());

        CompanionArchiveService.Preview preview = importer.preview(temp);
        assertEquals("小鲸", preview.name());
        assertEquals("uid-1", preview.companionUid());
        assertEquals(2L, preview.counts().get("messages"));
        assertEquals(null, preview.existingCompanionId());
    }

    @Test
    @DisplayName("导入：AUTO 且本机已有同一身份 → 返回 CONFLICT，不写任何一行")
    void importConflictDoesNotWrite() throws Exception {
        newService().exportToDirectory(COMPANION_ID, temp);
        CompanionArchiveService importer = newService();
        CompanionProfile existing = profile(500L);
        when(profiles.findByCompanionUid("uid-1")).thenReturn(Optional.of(existing));

        CompanionArchiveService.ImportResult result = importer.importFrom(temp,
                CompanionArchiveService.ImportMode.AUTO);

        assertEquals(CompanionArchiveService.ImportStatus.CONFLICT, result.status());
        assertEquals(500L, result.companionId());
        verify(profiles, never()).save(any());
        verify(threads, never()).save(any());
        verify(messages, never()).deleteByCompanionId(anyLong());
    }

    @Test
    @DisplayName("导入：本机没有她 → 新建角色，线程与消息主键重映射，摘要水位与惦记来源指向新消息")
    void importRemapsPrimaryKeys() throws Exception {
        newService().exportToDirectory(COMPANION_ID, temp);
        CompanionArchiveService importer = newService();
        when(profiles.findByCompanionUid("uid-1")).thenReturn(Optional.empty());
        List<CompanionThread> savedThreads = new ArrayList<>();
        List<CompanionMessage> savedMessages = new ArrayList<>();
        List<CompanionCommitment> savedCommitments = new ArrayList<>();
        wireImportWrites(savedThreads, savedMessages, savedCommitments);

        CompanionArchiveService.ImportResult result = importer.importFrom(temp,
                CompanionArchiveService.ImportMode.AUTO);

        assertEquals(CompanionArchiveService.ImportStatus.IMPORTED, result.status());
        assertEquals(500L, result.companionId());
        assertEquals("uid-1", result.companionUid(), "本机没有她时沿用包内身份（同一角色）");
        assertEquals(2L, result.counts().get("messages"));

        assertEquals(1, savedThreads.size());
        CompanionThread thread = savedThreads.get(0);
        assertEquals(500L, thread.getCompanionId());
        assertEquals("昨天聊的那些事", thread.getSummaryText());
        assertTrue(thread.getSummaryUptoMessageId() >= 1000L, "摘要水位必须指向新消息主键");

        assertEquals(2, savedMessages.size());
        assertTrue(savedMessages.stream().allMatch(m -> m.getThreadId() == 900L),
                "消息必须挂到新线程主键上：" + savedMessages.stream().map(CompanionMessage::getThreadId).toList());

        assertEquals(1, savedCommitments.size());
        assertEquals(1000L, savedCommitments.get(0).getSourceMessageId().longValue(),
                "惦记必须指向重映射后的消息");
    }

    @Test
    @DisplayName("导入：OVERWRITE → 先清空本机经历再写入，角色主键沿用本机那个")
    void overwriteClearsThenWrites() throws Exception {
        newService().exportToDirectory(COMPANION_ID, temp);
        CompanionArchiveService importer = newService();
        CompanionProfile existing = profile(500L);
        when(profiles.findByCompanionUid("uid-1")).thenReturn(Optional.of(existing));
        wireImportWrites(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());

        CompanionArchiveService.ImportResult result = importer.importFrom(temp,
                CompanionArchiveService.ImportMode.OVERWRITE);

        assertEquals(CompanionArchiveService.ImportStatus.IMPORTED, result.status());
        assertEquals(500L, result.companionId());
        verify(threads).deleteByCompanionId(500L);
        verify(messages).deleteByCompanionId(500L);
        verify(memories).deleteByCompanionId(500L);
        verify(diaries).deleteByCompanionId(500L);
        verify(moodLogs).deleteByCompanionId(500L);
        verify(notes).deleteByCompanionId(500L);
        verify(commitments).deleteByCompanionId(500L);
        assertEquals("uid-1", existing.getCompanionUid(), "覆盖时角色身份保持包内身份");
    }

    @Test
    @DisplayName("导入：NEW 且本机已有同一身份 → 生成新身份，两个角色并存")
    void importAsNewGeneratesIdentity() throws Exception {
        newService().exportToDirectory(COMPANION_ID, temp);
        CompanionArchiveService importer = newService();
        when(profiles.findByCompanionUid("uid-1")).thenReturn(Optional.of(profile(500L)));
        wireImportWrites(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());

        CompanionArchiveService.ImportResult result = importer.importFrom(temp,
                CompanionArchiveService.ImportMode.NEW);

        assertEquals(CompanionArchiveService.ImportStatus.IMPORTED, result.status());
        assertFalse("uid-1".equals(result.companionUid()), "另存为新角色必须换身份");
        verify(threads, never()).deleteByCompanionId(anyLong());
    }

    @Test
    @DisplayName("导入：包里没有 companion 清单 → 422（不误判成世界包）")
    void rejectsForeignPackage() {
        CompanionArchiveService importer = newService();
        BizExceptionHolder holder = new BizExceptionHolder();
        try {
            importer.importFrom(temp, CompanionArchiveService.ImportMode.AUTO);
        } catch (RuntimeException e) {
            holder.code = e instanceof com.holzyn.actor.shared.error.BizException biz ? biz.getCode() : 0;
        }
        assertEquals(422, holder.code);
    }

    /** 记录异常码的小容器（避免在断言里重复强转） */
    private static final class BizExceptionHolder {
        private int code;
    }

    // ------------------------------------------------------------------ 装配

    private CompanionArchiveService newService() {
        return new CompanionArchiveService(profiles, schedules, states, threads, messages, memories, diaries,
                moodLogs, notes, commitments, worldLinks, clock, bonds);
    }

    /** 导出源数据：一个角色、一天线程、两条消息、一条记忆/日记/心情/笔记/惦记 */
    private void wireExportSource() {
        CompanionProfile profile = profile(COMPANION_ID);
        when(profiles.findById(COMPANION_ID)).thenReturn(Optional.of(profile));

        CompanionSchedule schedule = new CompanionSchedule();
        schedule.setCompanionId(COMPANION_ID);
        when(schedules.findByCompanionId(COMPANION_ID)).thenReturn(Optional.of(schedule));

        CompanionState state = new CompanionState();
        state.setCompanionId(COMPANION_ID);
        state.setMood(70);
        state.setEnergy(0.8);
        state.setUpdatedAt(LocalDateTime.of(2026, 11, 20, 9, 0));
        when(states.findByCompanionId(COMPANION_ID)).thenReturn(Optional.of(state));
        // 关系数值现在住在 cmp.companion_bond（状态行不再持有亲密度）。
        when(bonds.intimacyRatio(COMPANION_ID)).thenReturn(0.45);

        CompanionThread thread = new CompanionThread();
        thread.setId(SOURCE_THREAD_ID);
        thread.setCompanionId(COMPANION_ID);
        thread.setLocalDate(LocalDate.of(2026, 11, 20));
        thread.setMessageCount(2);
        thread.setSummaryText("昨天聊的那些事");
        thread.setSummaryUptoMessageId(SOURCE_MESSAGE_ID);
        thread.setCreatedAt(LocalDateTime.of(2026, 11, 20, 20, 0));
        when(threads.findByCompanionIdOrderByIdAsc(COMPANION_ID)).thenReturn(List.of(thread));

        CompanionMessage first = message(SOURCE_MESSAGE_ID, SOURCE_THREAD_ID, "user", "在吗");
        CompanionMessage second = message(SOURCE_SECOND_MESSAGE_ID, SOURCE_THREAD_ID, "companion", "在呢");
        when(messages.findByCompanionIdAndIdGreaterThanOrderByIdAsc(eq(COMPANION_ID), anyLong(), any()))
                .thenAnswer(invocation -> ((Long) invocation.getArgument(1)) == 0L
                        ? List.of(first, second) : List.of());

        CompanionMemory memory = new CompanionMemory();
        memory.setId(31L);
        memory.setCompanionId(COMPANION_ID);
        memory.setKind(CompanionMemory.KIND_ABOUT_USER);
        memory.setContent("他喜欢雨天");
        memory.setImportance(4);
        memory.setSource("chat");
        when(memories.findByCompanionIdOrderByIdAsc(COMPANION_ID)).thenReturn(List.of(memory));

        CompanionDiary diary = new CompanionDiary();
        diary.setId(41L);
        diary.setCompanionId(COMPANION_ID);
        diary.setLocalDate(LocalDate.of(2026, 11, 19));
        diary.setContent("今天他回来得很晚。");
        diary.setCreatedAt(LocalDateTime.of(2026, 11, 19, 23, 0));
        when(diaries.findByCompanionIdOrderByLocalDateAsc(COMPANION_ID)).thenReturn(List.of(diary));

        CompanionMoodLog moodLog = new CompanionMoodLog();
        moodLog.setId(51L);
        moodLog.setCompanionId(COMPANION_ID);
        moodLog.setMood(70);
        moodLog.setDelta(5);
        moodLog.setSource(CompanionMoodLog.SOURCE_EVENT);
        moodLog.setCreatedAt(LocalDateTime.of(2026, 11, 20, 21, 0));
        when(moodLogs.findByCompanionIdAndIdGreaterThanOrderByIdAsc(eq(COMPANION_ID), anyLong(), any()))
                .thenAnswer(invocation -> ((Long) invocation.getArgument(1)) == 0L
                        ? List.of(moodLog) : List.of());

        CompanionNote note = new CompanionNote();
        note.setId(61L);
        note.setCompanionId(COMPANION_ID);
        note.setSummary("楼下的桂花开了。");
        note.setSourceKind(CompanionNote.KIND_INTEREST);
        note.setCreatedAt(LocalDateTime.of(2026, 11, 20, 18, 0));
        when(notes.findByCompanionIdOrderByIdAsc(COMPANION_ID)).thenReturn(List.of(note));

        CompanionCommitment commitment = new CompanionCommitment();
        commitment.setId(71L);
        commitment.setCompanionId(COMPANION_ID);
        commitment.setKind(CompanionCommitment.KIND_CARE);
        commitment.setContent("提醒他带伞");
        commitment.setStatus(CompanionCommitment.STATUS_PENDING);
        commitment.setSourceMessageId(SOURCE_MESSAGE_ID);
        commitment.setCreatedAt(LocalDateTime.of(2026, 11, 20, 20, 5));
        commitment.setUpdatedAt(LocalDateTime.of(2026, 11, 20, 20, 5));
        when(commitments.findByCompanionIdOrderByIdAsc(COMPANION_ID)).thenReturn(List.of(commitment));

        CompanionPresenceRecord link = new CompanionPresenceRecord();
        link.setCompanionId(COMPANION_ID);
        link.setProjectId(3L);
        link.setStatus(CompanionPresenceRecord.STATUS_LEFT);
        link.setEnteredAt(LocalDateTime.of(2026, 11, 18, 10, 0));
        when(worldLinks.findByCompanionIdOrderByIdAsc(COMPANION_ID)).thenReturn(List.of(link));
    }

    /** 导入侧写库桩：主档拿到 500，线程从 900 起，消息从 1000 起 */
    private void wireImportWrites(List<CompanionThread> savedThreads, List<CompanionMessage> savedMessages,
                                  List<CompanionCommitment> savedCommitments) {
        when(profiles.save(any(CompanionProfile.class))).thenAnswer(invocation -> {
            CompanionProfile profile = invocation.getArgument(0);
            if (profile.getId() == null) {
                profile.setId(500L);
            }
            return profile;
        });
        when(schedules.findByCompanionId(anyLong())).thenReturn(Optional.empty());
        when(states.findByCompanionId(anyLong())).thenReturn(Optional.empty());
        when(schedules.save(any(CompanionSchedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(states.save(any(CompanionState.class))).thenAnswer(inv -> inv.getArgument(0));

        AtomicLong threadIds = new AtomicLong(900L);
        when(threads.save(any(CompanionThread.class))).thenAnswer(invocation -> {
            CompanionThread thread = invocation.getArgument(0);
            if (thread.getId() == null) {
                thread.setId(threadIds.getAndIncrement());
            }
            if (!savedThreads.contains(thread)) {
                savedThreads.add(thread);
            }
            return thread;
        });

        AtomicLong messageIds = new AtomicLong(1000L);
        when(messages.saveAll(any())).thenAnswer(invocation -> {
            Iterable<CompanionMessage> rows = invocation.getArgument(0);
            List<CompanionMessage> out = new ArrayList<>();
            for (CompanionMessage row : rows) {
                row.setId(messageIds.getAndIncrement());
                savedMessages.add(row);
                out.add(row);
            }
            return out;
        });
        when(memories.saveAll(any())).thenAnswer(invocation -> toList(invocation.getArgument(0)));
        when(diaries.saveAll(any())).thenAnswer(invocation -> toList(invocation.getArgument(0)));
        when(moodLogs.saveAll(any())).thenAnswer(invocation -> toList(invocation.getArgument(0)));
        when(notes.saveAll(any())).thenAnswer(invocation -> toList(invocation.getArgument(0)));
        when(commitments.saveAll(any())).thenAnswer(invocation -> {
            List<CompanionCommitment> out = toList(invocation.getArgument(0));
            savedCommitments.addAll(out);
            return out;
        });
    }

    private static <T> List<T> toList(Iterable<T> rows) {
        List<T> out = new ArrayList<>();
        rows.forEach(out::add);
        return out;
    }

    private static CompanionProfile profile(Long id) {
        CompanionProfile profile = new CompanionProfile();
        profile.setId(id);
        profile.setCompanionUid("uid-1");
        profile.setName("小鲸");
        profile.setCallSign("你");
        profile.setTemplateKey("jingjing");
        profile.setPersonaJson("{\"identity\":\"鲸\"}");
        profile.setTimezone("Asia/Shanghai");
        profile.setStatus(1);
        profile.setCreatedAt(LocalDateTime.of(2026, 11, 1, 8, 0));
        profile.setUpdatedAt(LocalDateTime.of(2026, 11, 20, 22, 0));
        return profile;
    }

    private static CompanionMessage message(long id, long threadId, String role, String content) {
        CompanionMessage message = new CompanionMessage();
        message.setId(id);
        message.setCompanionId(COMPANION_ID);
        message.setThreadId(threadId);
        message.setRole(role);
        message.setContent(content);
        message.setCreatedAt(LocalDateTime.of(2026, 11, 20, 20, 10));
        return message;
    }
}
