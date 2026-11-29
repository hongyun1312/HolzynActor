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
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.PresenceClockPort;
import com.holzyn.actor.support.archive.ArchiveContent;
import com.holzyn.actor.support.archive.ArchiveContentImporter;
import com.holzyn.actor.support.archive.ArchiveDescriptor;
import com.holzyn.actor.support.archive.ArchiveImportReport;
import com.holzyn.actor.support.archive.ArchivePackage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 陪伴角色档案的打包与还原（{@code .holzyn} 容器里的 {@code companion} 内容块）。
 *
 * <p><b>为什么导出的是 JSON 而不是库文件</b>：陪伴数据住在目录库的 {@code cmp} schema 里，
 * 与其它模块共享同一个 H2 文件——没有"只属于她的库文件"可搬。把行导出成带字段名的 JSON，
 * 既跨设备可读、可人工检查，也让版本演进有落点（{@link CompanionArchiveData} 是包格式的唯一契约）。</p>
 *
 * <p><b>为什么不还原 {@code project_id}</b>：它是"导出那台机器上的世界主键"，跨设备后指向不存在
 * 的世界。导入后她一律回到陪伴空间；世界里发生过的事仍在记忆里（{@code scope=world:{id}} 原样保留），
 * 那是她的经历，不属于任何一台机器的索引。</p>
 *
 * <p><b>冲突处理</b>：按 {@code companionUid}（跨设备稳定身份）判断"本机是否已有她"。默认
 * {@link ImportMode#AUTO} 遇冲突不写库、返回冲突结果，由界面问用户"覆盖"还是"另存为新角色"，
 * 再带 {@link ImportMode#OVERWRITE} / {@link ImportMode#NEW} 重试——覆盖是不可逆操作，
 * 不能在用户没点头时替他把本机对话抹掉。</p>
 *
 * <p><b>为什么写库集中在这一个服务</b>：常规写入仍走各自的领域服务；本类只承担"整档还原"这一条
 * 批量路径（先清空再按包重建）。把它拆进每个领域服务，会让"逐条业务写入"与"整档还原"两种语义
 * 混在同一批方法里，反而更难保证一致性。</p>
 *
 * <p>所属模块：domain/companion（陪伴域）</p>
 */
@Service
public class CompanionArchiveService implements ArchiveContentImporter {

    private static final Logger log = LoggerFactory.getLogger(CompanionArchiveService.class);

    /** JSON 读写器（Jackson 3 / tools.jackson） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 文件名里的日期戳（本地日期，只用于人眼区分） */
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 文件名里非法字符（Windows 禁用字符 + 路径分隔符） */
    private static final String ILLEGAL_NAME_CHARS = "[\\\\/:*?\"<>|\\r\\n\\t]";

    /** 导入时每批落库的消息条数（兼顾内存与每批事务开销） */
    private static final int IMPORT_BATCH = 200;

    /** 她在读状态 */
    private static final int STATUS_ACTIVE = 1;

    private final CompanionProfileRepository profiles;
    private final CompanionScheduleRepository schedules;
    private final CompanionStateRepository states;
    private final CompanionThreadRepository threads;
    private final CompanionMessageRepository messages;
    private final CompanionMemoryRepository memories;
    private final CompanionDiaryRepository diaries;
    private final CompanionMoodLogRepository moodLogs;
    private final CompanionNoteRepository notes;
    private final CompanionCommitmentRepository commitments;
    private final CompanionPresenceRecordRepository worldLinks;
    private final PresenceClockPort clock;
    private final CompanionBondService bonds;

    public CompanionArchiveService(CompanionProfileRepository profiles,
                                   CompanionScheduleRepository schedules,
                                   CompanionStateRepository states,
                                   CompanionThreadRepository threads,
                                   CompanionMessageRepository messages,
                                   CompanionMemoryRepository memories,
                                   CompanionDiaryRepository diaries,
                                   CompanionMoodLogRepository moodLogs,
                                   CompanionNoteRepository notes,
                                   CompanionCommitmentRepository commitments,
                                   CompanionPresenceRecordRepository worldLinks,
                                   PresenceClockPort clock,
                                   CompanionBondService bonds) {
        this.profiles = profiles;
        this.schedules = schedules;
        this.states = states;
        this.threads = threads;
        this.messages = messages;
        this.memories = memories;
        this.diaries = diaries;
        this.moodLogs = moodLogs;
        this.notes = notes;
        this.commitments = commitments;
        this.worldLinks = worldLinks;
        this.clock = clock;
        this.bonds = bonds;
    }

    /** 导入语义 */
    public enum ImportMode {

        /** 本机没有她就新建；已存在则返回冲突（不写库） */
        AUTO,

        /** 另存为新角色（即使本机已有同一身份，也生成新的身份与角色） */
        NEW,

        /** 覆盖本机同一身份的角色（本机没有时按新建处理） */
        OVERWRITE;

        /**
         * 解析请求参数。
         *
         * @param raw 原始值（可空，空=AUTO）
         *
         * @return 模式
         *
         * @throws BizException 取值非法
         */
        public static ImportMode parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return AUTO;
            }
            String value = raw.trim().toUpperCase(java.util.Locale.ROOT);
            for (ImportMode mode : values()) {
                if (mode.name().equals(value)) {
                    return mode;
                }
            }
            throw new BizException(400, "未知的导入模式：" + raw + "（可选 AUTO / NEW / OVERWRITE）");
        }
    }

    /**
     * 导出结果。
     *
     * @param fileName    建议文件名
     * @param companionUid 稳定身份
     * @param name        她的名字
     * @param entries     包内文件数
     * @param bytes       包体字节数
     * @param counts      各表条目数
     * @param elapsedMs   耗时
     */
    public record ExportResult(String fileName, String companionUid, String name, int entries, long bytes,
                               Map<String, Long> counts, long elapsedMs) {
    }

    /**
     * 导入前预览（不解包落库）。
     *
     * @param name                 她的名字
     * @param companionUid         稳定身份
     * @param timezone             她的时区
     * @param createdAt            创建时间
     * @param exportedAt           打包时间
     * @param existingCompanionId  本机已有同一身份时的角色 ID（无冲突为空）
     * @param existingCompanionName 本机那个她的名字（无冲突为空）
     * @param counts               包内条目数
     */
    public record Preview(String name, String companionUid, String timezone, String createdAt, String exportedAt,
                          Long existingCompanionId, String existingCompanionName, Map<String, Long> counts) {
    }

    /** 导入状态 */
    public enum ImportStatus {

        /** 已写入本机 */
        IMPORTED,

        /** 本机已有同一身份，等待用户选择 */
        CONFLICT
    }

    /**
     * 导入结果。
     *
     * @param status       状态
     * @param companionId  本机角色 ID（冲突时是已存在的那个）
     * @param companionUid 本机落库的身份
     * @param name         她的名字
     * @param detail       面向用户的一句话
     * @param counts       实际写入的行数
     * @param elapsedMs    耗时
     */
    public record ImportResult(ImportStatus status, Long companionId, String companionUid, String name,
                               String detail, Map<String, Long> counts, long elapsedMs) {
    }

    @Override
    public String kind() {
        return CompanionArchiveFormat.CONTENT_KIND;
    }

    /**
     * 容器调用的导入入口（自动模式：冲突不写库，交给界面询问）。
     *
     * <p>事务标在这里而不是只标 {@link #importFrom}：容器是通过 Spring 代理调用本方法的，
     * 而 {@code importContent → importFrom} 属于自调用——只标 {@code importFrom} 时这条路径拿不到
     * 事务，覆盖导入的"先清空"会在没有事务的情况下执行。</p>
     *
     * @param content     清单里的内容块
     *
     * @param packageRoot 已解包的包根
     *
     * @return 容器可读的导入摘要
     */
    @Override
    @Transactional
    public ArchiveImportReport importContent(ArchiveContent content, Path packageRoot) {
        ImportResult result = importFrom(packageRoot, ImportMode.AUTO);
        if (result.status() == ImportStatus.CONFLICT) {
            return ArchiveImportReport.conflict(kind(), result.name(), result.companionId(), result.detail());
        }
        return ArchiveImportReport.imported(kind(), result.name(), result.companionId(), result.detail(),
                result.counts());
    }

    // ------------------------------------------------------------------ 导出

    /**
     * 建议的下载文件名（{@code <名字>-<uid8>-<yyyyMMdd>.holzyn}）。
     *
     * @param companionId 角色 ID
     *
     * @return 文件名（不含路径）
     *
     * @throws BizException 角色不存在
     */
    public String fileName(long companionId) {
        CompanionProfile profile = required(companionId);
        String uid = profile.getCompanionUid() == null ? "" : profile.getCompanionUid();
        String uid8 = uid.length() >= 8 ? uid.substring(0, 8) : uid;
        String name = profile.getName() == null || profile.getName().isBlank() ? "companion" : profile.getName();
        return name.replaceAll(ILLEGAL_NAME_CHARS, "_").trim() + "-" + uid8 + "-"
                + LocalDate.now().format(FILE_STAMP) + ".holzyn";
    }

    /**
     * 导出到输出流（临时目录打包，结束后清理）。
     *
     * @param companionId 角色 ID
     *
     * @param out         输出流（本方法不关闭它）
     *
     * @return 导出摘要
     */
    public ExportResult export(long companionId, OutputStream out) {
        long start = System.currentTimeMillis();
        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("holzyn-companion-export-");
            ExportResult staged = exportToDirectory(companionId, tmp);
            int entries = ArchivePackage.zipDirectory(tmp, out);
            long elapsed = System.currentTimeMillis() - start;
            log.info("[companion-archive] 导出完成 companion={} uid={} 条目={} 消息={} 耗时={}ms",
                    companionId, staged.companionUid(), entries, staged.counts().get("messages"), elapsed);
            return new ExportResult(fileName(companionId), staged.companionUid(), staged.name(), entries,
                    staged.bytes(), staged.counts(), elapsed);
        } catch (IOException e) {
            throw new BizException(409, "导出陪伴档案失败（可重试）：" + e.getMessage());
        } finally {
            ArchivePackage.deleteTreeQuietly(tmp);
        }
    }

    /**
     * 把档案写进给定目录（{@code companion/…} + {@code package.json}）。
     *
     * @param companionId 角色 ID
     *
     * @param root        目标根目录
     *
     * @return 导出摘要（bytes 为目录体积）
     *
     * @throws BizException 角色不存在或写文件失败
     */
    public ExportResult exportToDirectory(long companionId, Path root) {
        CompanionProfile profile = required(companionId);
        if (profile.getCompanionUid() == null || profile.getCompanionUid().isBlank()) {
            throw new BizException(409, "该角色缺少稳定身份（companion_uid），无法导出：" + companionId);
        }
        Path dir = root.resolve(CompanionArchiveFormat.DIR);
        Map<String, Long> counts = new LinkedHashMap<>();
        try {
            Files.createDirectories(dir);
            writeJson(dir.resolve(CompanionArchiveFormat.PROFILE_FILE), toProfile(profile));
            writeJson(dir.resolve(CompanionArchiveFormat.SCHEDULE_FILE), toSchedule(companionId));
            writeJson(dir.resolve(CompanionArchiveFormat.STATE_FILE), toState(companionId));

            List<CompanionArchiveData.Thread> threadRows = new ArrayList<>();
            for (CompanionThread thread : threads.findByCompanionIdOrderByIdAsc(companionId)) {
                threadRows.add(toThread(thread));
            }
            writeJson(dir.resolve(CompanionArchiveFormat.THREADS_FILE),
                    new CompanionArchiveData.Threads(threadRows));
            counts.put("threads", (long) threadRows.size());

            counts.put("messages", writeLines(dir.resolve(CompanionArchiveFormat.MESSAGES_FILE),
                    writeMessages(companionId)));

            List<CompanionArchiveData.Memory> memoryRows = new ArrayList<>();
            for (CompanionMemory memory : memories.findByCompanionIdOrderByIdAsc(companionId)) {
                memoryRows.add(toMemory(memory));
            }
            writeJson(dir.resolve(CompanionArchiveFormat.MEMORIES_FILE),
                    new CompanionArchiveData.Memories(memoryRows));
            counts.put("memories", (long) memoryRows.size());

            List<CompanionArchiveData.Diary> diaryRows = new ArrayList<>();
            for (CompanionDiary diary : diaries.findByCompanionIdOrderByLocalDateAsc(companionId)) {
                diaryRows.add(toDiary(diary));
            }
            writeJson(dir.resolve(CompanionArchiveFormat.DIARIES_FILE),
                    new CompanionArchiveData.Diaries(diaryRows));
            counts.put("diaries", (long) diaryRows.size());

            counts.put("moodLogs", writeLines(dir.resolve(CompanionArchiveFormat.MOOD_LOGS_FILE),
                    writeMoodLogs(companionId)));

            List<CompanionArchiveData.Note> noteRows = new ArrayList<>();
            for (CompanionNote note : notes.findByCompanionIdOrderByIdAsc(companionId)) {
                noteRows.add(toNote(note));
            }
            writeJson(dir.resolve(CompanionArchiveFormat.NOTES_FILE), new CompanionArchiveData.Notes(noteRows));
            counts.put("notes", (long) noteRows.size());

            List<CompanionArchiveData.Commitment> commitmentRows = new ArrayList<>();
            for (CompanionCommitment commitment : commitments.findByCompanionIdOrderByIdAsc(companionId)) {
                commitmentRows.add(toCommitment(commitment));
            }
            writeJson(dir.resolve(CompanionArchiveFormat.COMMITMENTS_FILE),
                    new CompanionArchiveData.Commitments(commitmentRows));
            counts.put("commitments", (long) commitmentRows.size());

            List<CompanionArchiveData.WorldLink> linkRows = new ArrayList<>();
            for (CompanionPresenceRecord record : worldLinks.findByCompanionIdOrderByIdAsc(companionId)) {
                linkRows.add(new CompanionArchiveData.WorldLink(record.getProjectId(), record.getStatus(),
                        text(record.getEnteredAt()), text(record.getLeftAt()), text(record.getUpdatedAt())));
            }
            writeJson(dir.resolve(CompanionArchiveFormat.WORLD_LINKS_FILE),
                    new CompanionArchiveData.WorldLinks(linkRows));

            ArchiveDescriptor descriptor = new ArchiveDescriptor(ArchivePackage.FORMAT,
                    ArchivePackage.FORMAT_VERSION, LocalDateTime.now().toString(), producer(),
                    List.of(new ArchiveContent(CompanionArchiveFormat.CONTENT_KIND,
                            CompanionArchiveFormat.CONTENT_VERSION, CompanionArchiveFormat.DIR,
                            profile.getName(), counts, null)));
            ArchivePackage.writeDescriptor(root, descriptor);
            return new ExportResult(fileName(companionId), profile.getCompanionUid(), profile.getName(),
                    ArchivePackage.listEntries(root).size(), ArchivePackage.dirSize(root), counts, 0L);
        } catch (IOException e) {
            throw new BizException(409, "写入陪伴档案失败：" + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 预览

    /**
     * 读包内摘要（不落库）。
     *
     * @param packageRoot 已解包的包根
     *
     * @return 预览
     *
     * @throws BizException 不是陪伴档案包或包内主档缺失
     */
    public Preview preview(Path packageRoot) {
        ArchiveContent content = requireCompanionContent(packageRoot);
        Path dir = contentDir(packageRoot, content);
        CompanionArchiveData.Profile profile = readJson(dir.resolve(CompanionArchiveFormat.PROFILE_FILE),
                CompanionArchiveData.Profile.class);
        if (profile == null) {
            throw new BizException(400, "档案包缺少主档：" + CompanionArchiveFormat.PROFILE_FILE);
        }
        requireIdentity(profile);
        Optional<CompanionProfile> existing = profiles.findByCompanionUid(profile.companionUid().trim());
        ArchiveDescriptor descriptor = readDescriptorOrNull(packageRoot);
        Map<String, Long> counts = content.counts() == null ? Map.of() : new LinkedHashMap<>(content.counts());
        String exportedAt = descriptor == null ? null : descriptor.createdAt();
        return new Preview(profile.name(), profile.companionUid().trim(), profile.timezone(),
                profile.createdAt(), exportedAt,
                existing.map(CompanionProfile::getId).orElse(null),
                existing.map(CompanionProfile::getName).orElse(null), counts);
    }

    // ------------------------------------------------------------------ 导入

    /**
     * 从已解包的包根导入（写库）。
     *
     * @param packageRoot 包根
     *
     * @param mode        导入模式
     *
     * @return 导入结果（冲突时不写库）
     *
     * @throws BizException 包内容不合法
     */
    @Transactional
    public ImportResult importFrom(Path packageRoot, ImportMode mode) {
        long start = System.currentTimeMillis();
        ImportMode effectiveMode = mode == null ? ImportMode.AUTO : mode;
        ArchiveContent content = requireCompanionContent(packageRoot);
        Path dir = contentDir(packageRoot, content);

        CompanionArchiveData.Profile profileData = readJson(dir.resolve(CompanionArchiveFormat.PROFILE_FILE),
                CompanionArchiveData.Profile.class);
        if (profileData == null) {
            throw new BizException(400, "档案包缺少主档：" + CompanionArchiveFormat.PROFILE_FILE);
        }
        requireIdentity(profileData);
        String sourceUid = profileData.companionUid().trim();
        Optional<CompanionProfile> existing = profiles.findByCompanionUid(sourceUid);
        if (existing.isPresent() && effectiveMode == ImportMode.AUTO) {
            return new ImportResult(ImportStatus.CONFLICT, existing.get().getId(), sourceUid,
                    existing.get().getName(), "本机已有同一角色（" + existing.get().getName()
                    + "）：选择覆盖或另存为新角色后再导入", Map.of(),
                    System.currentTimeMillis() - start);
        }

        boolean overwrite = existing.isPresent() && effectiveMode == ImportMode.OVERWRITE;
        String targetUid = (existing.isPresent() && !overwrite) || uidTaken(sourceUid, existing)
                ? UUID.randomUUID().toString() : sourceUid;
        LocalDateTime now = nowAt(profileData.timezone());
        CompanionProfile profile = overwrite ? existing.get() : new CompanionProfile();
        // 覆盖导入保留本机原有的世界归属：project_id 是"这台机器上的世界主键"，
        // 包里的那个值属于导出机；同机备份还原时把本机绑定抹掉反而会丢信息。
        Long localProjectId = overwrite ? existing.get().getProjectId() : null;
        applyProfile(profile, profileData, targetUid, now, localProjectId);
        CompanionProfile saved = profiles.save(profile);
        long companionId = saved.getId();
        Map<String, Long> counts = new LinkedHashMap<>();

        if (overwrite) {
            clearCompanionData(companionId);
        }
        upsertSchedule(companionId, dir);
        upsertState(companionId, dir, now);

        Map<Long, Long> threadIdMap = new HashMap<>();
        Map<Long, CompanionThread> threadByNewId = new HashMap<>();
        Set<Long> pendingSummary = new HashSet<>();
        List<CompanionThread> threadEntities = readThreads(dir, companionId, pendingSummary, now);
        for (CompanionThread thread : threadEntities) {
            Long oldId = thread.getId();
            thread.setId(null);
            CompanionThread savedThread = threads.save(thread);
            threadIdMap.put(oldId, savedThread.getId());
            threadByNewId.put(savedThread.getId(), savedThread);
        }
        counts.put("threads", (long) threadEntities.size());

        List<CompanionArchiveData.Commitment> commitmentRows = readCommitments(dir);
        Set<Long> neededMessageIds = new HashSet<>(pendingSummary);
        for (CompanionArchiveData.Commitment row : commitmentRows) {
            if (row.sourceMessageId() != null) {
                neededMessageIds.add(row.sourceMessageId());
            }
        }
        Map<Long, Long> messageIdMap = new HashMap<>();
        counts.put("messages", importMessages(dir, companionId, threadIdMap, neededMessageIds, messageIdMap, now));

        for (CompanionThread thread : threadByNewId.values()) {
            if (thread.getSummaryUptoMessageId() != null) {
                // 指向的消息不在包内（档案被手工裁过）时置空：保留旧 id 会指向本机另一条无关消息
                thread.setSummaryUptoMessageId(messageIdMap.get(thread.getSummaryUptoMessageId()));
                threads.save(thread);
            }
        }

        counts.put("memories", importMemories(dir, companionId, now));
        counts.put("diaries", importDiaries(dir, companionId, now));
        counts.put("moodLogs", importMoodLogs(dir, companionId, now));
        counts.put("notes", importNotes(dir, companionId, now));
        counts.put("commitments", importCommitments(companionId, commitmentRows, messageIdMap, now));

        long elapsed = System.currentTimeMillis() - start;
        log.info("[companion-archive] 导入完成 companion={} uid={} 覆盖={} 计数={} 耗时={}ms",
                companionId, targetUid, overwrite, counts, elapsed);
        return new ImportResult(ImportStatus.IMPORTED, companionId, targetUid, saved.getName(),
                overwrite ? "已覆盖本机同名角色" : "已导入", counts, elapsed);
    }

    // ------------------------------------------------------------------ 导入内部

    /** 清空某角色的全部经历（覆盖导入：包内容就是她的全部历史）。 */
    private void clearCompanionData(long companionId) {
        threads.deleteByCompanionId(companionId);
        messages.deleteByCompanionId(companionId);
        memories.deleteByCompanionId(companionId);
        diaries.deleteByCompanionId(companionId);
        moodLogs.deleteByCompanionId(companionId);
        notes.deleteByCompanionId(companionId);
        commitments.deleteByCompanionId(companionId);
    }

    /**
     * 主档写入（新角色带新身份；覆盖时沿用本机行，只换内容）。
     *
     * @param profile        目标实体
     * @param data           包内主档
     * @param uid            最终身份
     * @param now            她的本地时间（缺字段时的兜底）
     * @param localProjectId 本机世界归属（覆盖时保留；新建时为 {@code null}）
     */
    private void applyProfile(CompanionProfile profile, CompanionArchiveData.Profile data, String uid,
                              LocalDateTime now, Long localProjectId) {
        profile.setCompanionUid(uid);
        profile.setProjectId(localProjectId);
        profile.setName(data.name().trim());
        profile.setCallSign(data.callSign());
        profile.setAvatarUrl(data.avatarUrl());
        profile.setTemplateKey(data.templateKey() == null || data.templateKey().isBlank()
                ? "jingjing" : data.templateKey());
        profile.setPersonaJson(data.personaJson() == null ? "{}" : data.personaJson());
        profile.setSystemPrompt(data.systemPrompt());
        profile.setTimezone(validTimezone(data.timezone()));
        profile.setStatus(data.status() == null ? STATUS_ACTIVE : data.status());
        profile.setCreatedAt(dateTime(data.createdAt(), now));
        profile.setUpdatedAt(dateTime(data.updatedAt(), now));
    }

    private void upsertSchedule(long companionId, Path dir) {
        CompanionArchiveData.Schedule data = readJson(dir.resolve(CompanionArchiveFormat.SCHEDULE_FILE),
                CompanionArchiveData.Schedule.class);
        if (data == null) {
            return;
        }
        CompanionSchedule schedule = schedules.findByCompanionId(companionId).orElseGet(CompanionSchedule::new);
        schedule.setCompanionId(companionId);
        if (data.weekdayWake() != null) {
            schedule.setWeekdayWake(data.weekdayWake());
        }
        if (data.weekdaySleep() != null) {
            schedule.setWeekdaySleep(data.weekdaySleep());
        }
        if (data.weekendWake() != null) {
            schedule.setWeekendWake(data.weekendWake());
        }
        if (data.weekendSleep() != null) {
            schedule.setWeekendSleep(data.weekendSleep());
        }
        if (data.holidayAware() != null) {
            schedule.setHolidayAware(data.holidayAware());
        }
        if (data.sleepPolicy() != null) {
            schedule.setSleepPolicy(data.sleepPolicy());
        }
        schedules.save(schedule);
    }

    private void upsertState(long companionId, Path dir, LocalDateTime now) {
        CompanionArchiveData.State data = readJson(dir.resolve(CompanionArchiveFormat.STATE_FILE),
                CompanionArchiveData.State.class);
        if (data == null) {
            return;
        }
        CompanionState state = states.findByCompanionId(companionId).orElseGet(CompanionState::new);
        state.setCompanionId(companionId);
        if (data.mood() != null) {
            state.setMood(data.mood());
        }
        state.setDimsJson(data.dimsJson());
        if (data.energy() != null) {
            state.setEnergy(data.energy());
        }
        if (data.phase() != null) {
            state.setPhase(data.phase());
        }
        state.setWokenAt(dateTime(data.wokenAt(), null));
        if (data.lastTickEpochMs() != null) {
            state.setLastTickEpochMs(data.lastTickEpochMs());
        }
        if (data.lastDecayEpochMs() != null) {
            state.setLastDecayEpochMs(data.lastDecayEpochMs());
        }
        state.setUpdatedAt(dateTime(data.updatedAt(), now));
        states.save(state);
        // 关系数值已迁到 cmp.companion_bond（状态行不再持有亲密度）；档案只带这一个关系字段。
        if (data.intimacy() != null) {
            bonds.restoreIntimacy(companionId, (int) Math.round(data.intimacy() * 100), clock.nowEpochMilli());
        }
    }

    private List<CompanionThread> readThreads(Path dir, long companionId, Set<Long> pendingSummary,
                                              LocalDateTime now) {
        CompanionArchiveData.Threads file = readJson(dir.resolve(CompanionArchiveFormat.THREADS_FILE),
                CompanionArchiveData.Threads.class);
        List<CompanionThread> out = new ArrayList<>();
        if (file == null || file.threads() == null) {
            return out;
        }
        for (CompanionArchiveData.Thread row : file.threads()) {
            if (row == null) {
                continue;
            }
            CompanionThread thread = new CompanionThread();
            thread.setCompanionId(companionId);
            thread.setLocalDate(localDate(row.localDate(), now.toLocalDate()));
            thread.setTitle(row.title());
            thread.setMessageCount(row.messageCount() == null ? 0 : row.messageCount());
            thread.setLastMessageAt(dateTime(row.lastMessageAt(), null));
            thread.setClosedAt(dateTime(row.closedAt(), null));
            thread.setCreatedAt(dateTime(row.createdAt(), now));
            thread.setSummaryText(row.summaryText());
            thread.setSummaryAt(dateTime(row.summaryAt(), null));
            thread.setLastPromptTokens(row.lastPromptTokens());
            thread.setLastPromptTokensAt(dateTime(row.lastPromptTokensAt(), null));
            thread.setSummaryUptoMessageId(row.summaryUptoMessageId());
            if (row.summaryUptoMessageId() != null) {
                pendingSummary.add(row.summaryUptoMessageId());
            }
            // 旧主键只用于建立映射：先塞进实体，保存前清空
            thread.setId(row.id());
            out.add(thread);
        }
        return out;
    }

    private long importMessages(Path dir, long companionId, Map<Long, Long> threadIdMap,
                                Set<Long> neededIds, Map<Long, Long> messageIdMap, LocalDateTime now) {
        Path file = dir.resolve(CompanionArchiveFormat.MESSAGES_FILE);
        if (!Files.isRegularFile(file)) {
            return 0L;
        }
        long imported = 0;
        List<CompanionMessage> batch = new ArrayList<>(IMPORT_BATCH);
        List<Long> batchOldIds = new ArrayList<>(IMPORT_BATCH);
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                CompanionArchiveData.Message row = parseLine(line, CompanionArchiveData.Message.class);
                if (row == null || row.role() == null) {
                    continue;
                }
                Long mappedThread = threadIdMap.get(row.threadId());
                if (mappedThread == null) {
                    // 线程不在包内（档案被手工裁过）：跳过这条消息而不是整包失败
                    continue;
                }
                CompanionMessage message = new CompanionMessage();
                message.setCompanionId(companionId);
                message.setThreadId(mappedThread);
                message.setRole(row.role());
                message.setContent(row.content() == null ? "" : row.content());
                message.setSegmentsJson(row.segmentsJson());
                message.setProactive(Boolean.TRUE.equals(row.proactive()));
                message.setProactiveKind(row.proactiveKind());
                message.setReadAt(dateTime(row.readAt(), null));
                message.setMoodSnapshot(row.moodSnapshot());
                message.setCreatedAt(dateTime(row.createdAt(), now));
                batch.add(message);
                batchOldIds.add(row.id());
                if (batch.size() >= IMPORT_BATCH) {
                    imported += flushMessages(batch, batchOldIds, neededIds, messageIdMap);
                }
            }
            imported += flushMessages(batch, batchOldIds, neededIds, messageIdMap);
        } catch (IOException e) {
            throw new BizException(400, "读取档案包消息失败：" + e.getMessage());
        }
        return imported;
    }

    /**
     * 批量落库一批消息，并记录"被引用的旧消息 id → 新主键"。
     *
     * <p>旧 id 与实体并行保存（而不是塞进实体的 {@code id} 字段）：带着 id 调 {@code save} 会走
     * merge 而不是 insert，反而会把本机已有数据合并进来。{@code saveAll} 按入参顺序返回，
     * 因此两个列表的下标一一对应。</p>
     */
    private long flushMessages(List<CompanionMessage> batch, List<Long> oldIds, Set<Long> neededIds,
                               Map<Long, Long> messageIdMap) {
        if (batch.isEmpty()) {
            return 0L;
        }
        List<CompanionMessage> rows = new ArrayList<>(batch);
        List<Long> olds = new ArrayList<>(oldIds);
        batch.clear();
        oldIds.clear();
        List<CompanionMessage> saved = messages.saveAll(rows);
        for (int i = 0; i < saved.size() && i < olds.size(); i++) {
            Long oldId = olds.get(i);
            if (oldId != null && neededIds.contains(oldId)) {
                messageIdMap.put(oldId, saved.get(i).getId());
            }
        }
        return saved.size();
    }

    private long importMemories(Path dir, long companionId, LocalDateTime now) {
        CompanionArchiveData.Memories file = readJson(dir.resolve(CompanionArchiveFormat.MEMORIES_FILE),
                CompanionArchiveData.Memories.class);
        if (file == null || file.memories() == null) {
            return 0L;
        }
        List<CompanionMemory> rows = new ArrayList<>();
        for (CompanionArchiveData.Memory row : file.memories()) {
            if (row == null || row.content() == null) {
                continue;
            }
            CompanionMemory memory = new CompanionMemory();
            memory.setCompanionId(companionId);
            memory.setKind(row.kind() == null ? "fact" : row.kind());
            memory.setContent(row.content());
            memory.setImportance(row.importance() == null ? 3 : row.importance());
            memory.setSource(row.source() == null ? "chat" : row.source());
            memory.setScope(row.scope());
            memory.setCreatedAt(dateTime(row.createdAt(), now));
            rows.add(memory);
        }
        memories.saveAll(rows);
        return rows.size();
    }

    private long importDiaries(Path dir, long companionId, LocalDateTime now) {
        CompanionArchiveData.Diaries file = readJson(dir.resolve(CompanionArchiveFormat.DIARIES_FILE),
                CompanionArchiveData.Diaries.class);
        if (file == null || file.diaries() == null) {
            return 0L;
        }
        List<CompanionDiary> rows = new ArrayList<>();
        for (CompanionArchiveData.Diary row : file.diaries()) {
            if (row == null || row.content() == null) {
                continue;
            }
            CompanionDiary diary = new CompanionDiary();
            diary.setCompanionId(companionId);
            diary.setLocalDate(localDate(row.localDate(), now.toLocalDate()));
            diary.setContent(row.content());
            diary.setMoodSummary(row.moodSummary());
            diary.setMemoryWritten(Boolean.TRUE.equals(row.memoryWritten()));
            diary.setCreatedAt(dateTime(row.createdAt(), now));
            rows.add(diary);
        }
        diaries.saveAll(rows);
        return rows.size();
    }

    private long importMoodLogs(Path dir, long companionId, LocalDateTime now) {
        Path file = dir.resolve(CompanionArchiveFormat.MOOD_LOGS_FILE);
        if (!Files.isRegularFile(file)) {
            return 0L;
        }
        List<CompanionMoodLog> batch = new ArrayList<>(IMPORT_BATCH);
        long imported = 0;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                CompanionArchiveData.MoodLog row = parseLine(line, CompanionArchiveData.MoodLog.class);
                if (row == null || row.mood() == null) {
                    continue;
                }
                CompanionMoodLog log = new CompanionMoodLog();
                log.setCompanionId(companionId);
                log.setMood(row.mood());
                log.setDelta(row.delta() == null ? 0 : row.delta());
                log.setDimsJson(row.dimsJson());
                log.setReason(row.reason());
                log.setSource(row.source() == null ? CompanionMoodLog.SOURCE_EVENT : row.source());
                log.setConfidence(row.confidence());
                log.setCreatedAt(dateTime(row.createdAt(), now));
                batch.add(log);
                if (batch.size() >= IMPORT_BATCH) {
                    imported += moodLogs.saveAll(batch).size();
                    batch.clear();
                }
            }
            imported += moodLogs.saveAll(batch).size();
        } catch (IOException e) {
            throw new BizException(400, "读取档案包心情记录失败：" + e.getMessage());
        }
        return imported;
    }

    private long importNotes(Path dir, long companionId, LocalDateTime now) {
        CompanionArchiveData.Notes file = readJson(dir.resolve(CompanionArchiveFormat.NOTES_FILE),
                CompanionArchiveData.Notes.class);
        if (file == null || file.notes() == null) {
            return 0L;
        }
        List<CompanionNote> rows = new ArrayList<>();
        for (CompanionArchiveData.Note row : file.notes()) {
            if (row == null || row.summary() == null) {
                continue;
            }
            CompanionNote note = new CompanionNote();
            note.setCompanionId(companionId);
            note.setTopic(row.topic());
            note.setSummary(row.summary());
            note.setSourceKind(row.sourceKind() == null ? CompanionNote.KIND_INTEREST : row.sourceKind());
            note.setShared(Boolean.TRUE.equals(row.shared()));
            note.setCreatedAt(dateTime(row.createdAt(), now));
            rows.add(note);
        }
        notes.saveAll(rows);
        return rows.size();
    }

    private List<CompanionArchiveData.Commitment> readCommitments(Path dir) {
        CompanionArchiveData.Commitments file = readJson(dir.resolve(CompanionArchiveFormat.COMMITMENTS_FILE),
                CompanionArchiveData.Commitments.class);
        return file == null || file.commitments() == null ? List.of() : file.commitments();
    }

    private long importCommitments(long companionId, List<CompanionArchiveData.Commitment> rows,
                                   Map<Long, Long> messageIdMap, LocalDateTime now) {
        List<CompanionCommitment> out = new ArrayList<>();
        for (CompanionArchiveData.Commitment row : rows) {
            if (row == null || row.content() == null) {
                continue;
            }
            CompanionCommitment commitment = new CompanionCommitment();
            commitment.setCompanionId(companionId);
            commitment.setKind(row.kind() == null ? CompanionCommitment.KIND_CARE : row.kind());
            commitment.setContent(row.content());
            commitment.setDueAt(dateTime(row.dueAt(), null));
            commitment.setStatus(row.status() == null ? CompanionCommitment.STATUS_PENDING : row.status());
            Long source = row.sourceMessageId();
            commitment.setSourceMessageId(source == null ? null : messageIdMap.get(source));
            commitment.setPostponeCount(row.postponeCount() == null ? 0 : row.postponeCount());
            commitment.setCreatedAt(dateTime(row.createdAt(), now));
            commitment.setUpdatedAt(dateTime(row.updatedAt(), now));
            out.add(commitment);
        }
        commitments.saveAll(out);
        return out.size();
    }

    // ------------------------------------------------------------------ 包结构

    private ArchiveContent requireCompanionContent(Path packageRoot) {
        ArchiveDescriptor descriptor = readDescriptorOrNull(packageRoot);
        if (descriptor == null) {
            throw new BizException(422, "不是陪伴角色档案包：缺 " + ArchivePackage.DESCRIPTOR_ENTRY
                    + "（旧版世界包不含容器清单）");
        }
        ArchiveContent content = descriptor.find(CompanionArchiveFormat.CONTENT_KIND).orElse(null);
        if (content == null) {
            throw new BizException(422, "这个包里没有陪伴角色档案（内含内容：" + descriptor.kinds() + "）");
        }
        if (content.version() != null && !content.version().isBlank()
                && !CompanionArchiveFormat.CONTENT_VERSION.equals(content.version().trim())) {
            throw new BizException(422, "陪伴档案版本不兼容：包=" + content.version()
                    + "，本机支持=" + CompanionArchiveFormat.CONTENT_VERSION);
        }
        return content;
    }

    private Path contentDir(Path packageRoot, ArchiveContent content) {
        Path root = packageRoot.toAbsolutePath().normalize();
        String rel = content.normalizedPath();
        Path dir = rel.isEmpty() ? root : root.resolve(rel).normalize();
        if (!dir.startsWith(root)) {
            throw new BizException(400, "档案包内容块路径非法：" + content.path());
        }
        if (!Files.isDirectory(dir)) {
            throw new BizException(400, "档案包内容块缺失：" + (rel.isEmpty() ? "/" : rel));
        }
        return dir;
    }

    private ArchiveDescriptor readDescriptorOrNull(Path packageRoot) {
        try {
            return ArchivePackage.readDescriptor(packageRoot);
        } catch (IllegalArgumentException e) {
            throw new BizException(400, e.getMessage());
        }
    }

    private static void requireIdentity(CompanionArchiveData.Profile profile) {
        if (profile.name() == null || profile.name().isBlank()) {
            throw new BizException(400, "档案包缺角色名字（profile.json 的 name）");
        }
        if (profile.companionUid() == null || profile.companionUid().isBlank()) {
            throw new BizException(400, "档案包缺角色身份（profile.json 的 companionUid）");
        }
    }

    /** 身份是否已被占用（覆盖模式除外；查全部状态，软删的角色也算占用） */
    private boolean uidTaken(String uid, Optional<CompanionProfile> existing) {
        if (existing.isPresent()) {
            return false;
        }
        return profiles.findByCompanionUid(uid).isPresent();
    }

    // ------------------------------------------------------------------ DTO 转换

    private CompanionArchiveData.Profile toProfile(CompanionProfile profile) {
        return new CompanionArchiveData.Profile(profile.getCompanionUid(), profile.getProjectId(),
                profile.getName(), profile.getCallSign(), profile.getAvatarUrl(), profile.getTemplateKey(),
                profile.getPersonaJson(), profile.getSystemPrompt(), profile.getTimezone(), profile.getStatus(),
                text(profile.getCreatedAt()), text(profile.getUpdatedAt()));
    }

    private CompanionArchiveData.Schedule toSchedule(long companionId) {
        CompanionSchedule schedule = schedules.findByCompanionId(companionId).orElse(null);
        if (schedule == null) {
            return null;
        }
        return new CompanionArchiveData.Schedule(schedule.getWeekdayWake(), schedule.getWeekdaySleep(),
                schedule.getWeekendWake(), schedule.getWeekendSleep(), schedule.isHolidayAware(),
                schedule.getSleepPolicy());
    }

    private CompanionArchiveData.State toState(long companionId) {
        CompanionState state = states.findByCompanionId(companionId).orElse(null);
        if (state == null) {
            return null;
        }
        return new CompanionArchiveData.State(state.getMood(), state.getDimsJson(), state.getEnergy(),
                bonds.intimacyRatio(companionId), state.getPhase(), text(state.getWokenAt()),
                state.getLastTickEpochMs(), state.getLastDecayEpochMs(), text(state.getUpdatedAt()));
    }

    private static CompanionArchiveData.Thread toThread(CompanionThread thread) {
        return new CompanionArchiveData.Thread(thread.getId(), text(thread.getLocalDate()), thread.getTitle(),
                thread.getMessageCount(), text(thread.getLastMessageAt()), text(thread.getClosedAt()),
                text(thread.getCreatedAt()), thread.getSummaryText(), thread.getSummaryUptoMessageId(),
                text(thread.getSummaryAt()), thread.getLastPromptTokens(), text(thread.getLastPromptTokensAt()));
    }

    private static CompanionArchiveData.Message toMessage(CompanionMessage message) {
        return new CompanionArchiveData.Message(message.getId(), message.getThreadId(), message.getRole(),
                message.getContent(), message.getSegmentsJson(), message.isProactive(), message.getProactiveKind(),
                text(message.getReadAt()), message.getMoodSnapshot(), text(message.getCreatedAt()));
    }

    private static CompanionArchiveData.Memory toMemory(CompanionMemory memory) {
        return new CompanionArchiveData.Memory(memory.getId(), memory.getKind(), memory.getContent(),
                memory.getImportance(), memory.getSource(), memory.getScope(), text(memory.getCreatedAt()));
    }

    private static CompanionArchiveData.Diary toDiary(CompanionDiary diary) {
        return new CompanionArchiveData.Diary(diary.getId(), text(diary.getLocalDate()), diary.getContent(),
                diary.getMoodSummary(), diary.isMemoryWritten(), text(diary.getCreatedAt()));
    }

    private static CompanionArchiveData.MoodLog toMoodLog(CompanionMoodLog log) {
        return new CompanionArchiveData.MoodLog(log.getId(), log.getMood(), log.getDelta(), log.getDimsJson(),
                log.getReason(), log.getSource(), log.getConfidence(), text(log.getCreatedAt()));
    }

    private static CompanionArchiveData.Note toNote(CompanionNote note) {
        return new CompanionArchiveData.Note(note.getId(), note.getTopic(), note.getSummary(),
                note.getSourceKind(), note.isShared(), text(note.getCreatedAt()));
    }

    private static CompanionArchiveData.Commitment toCommitment(CompanionCommitment commitment) {
        return new CompanionArchiveData.Commitment(commitment.getId(), commitment.getKind(),
                commitment.getContent(), text(commitment.getDueAt()), commitment.getStatus(),
                commitment.getSourceMessageId(), commitment.getPostponeCount(),
                text(commitment.getCreatedAt()), text(commitment.getUpdatedAt()));
    }

    private Iterable<String> writeMessages(long companionId) {
        return () -> new PagedJsonIterator<>(
                cursor -> messages.findByCompanionIdAndIdGreaterThanOrderByIdAsc(
                        companionId, cursor, PageRequest.of(0, CompanionArchiveFormat.PAGE_SIZE)),
                CompanionMessage::getId,
                CompanionArchiveService::toMessage);
    }

    private Iterable<String> writeMoodLogs(long companionId) {
        return () -> new PagedJsonIterator<>(
                cursor -> moodLogs.findByCompanionIdAndIdGreaterThanOrderByIdAsc(
                        companionId, cursor, PageRequest.of(0, CompanionArchiveFormat.PAGE_SIZE)),
                CompanionMoodLog::getId,
                CompanionArchiveService::toMoodLog);
    }

    /**
     * 按游标分页、逐行序列化的迭代器。
     *
     * <p><b>为什么不用 {@code findAll} 再写</b>：一个聊了几个月的角色可能有几十万条消息，
     * 全读进内存再序列化会让导出在低配机器上 OOM。这里每次只持有一页（{@value #PAGE_SIZE} 条），
     * 调用方拿一行写一行。</p>
     *
     * @param <T> 行类型
     */
    private static final class PagedJsonIterator<T> implements java.util.Iterator<String> {

        /** 按游标读一页 */
        private interface PageReader<T> {
            List<T> read(long afterId);
        }

        private final PageReader<T> reader;
        private final java.util.function.Function<T, Long> idOf;
        private final java.util.function.Function<T, Object> toJson;
        private final List<T> page = new ArrayList<>();
        private int index;
        private long cursor;
        private boolean exhausted;

        PagedJsonIterator(PageReader<T> reader, java.util.function.Function<T, Long> idOf,
                          java.util.function.Function<T, Object> toJson) {
            this.reader = reader;
            this.idOf = idOf;
            this.toJson = toJson;
        }

        @Override
        public boolean hasNext() {
            if (index < page.size()) {
                return true;
            }
            if (exhausted) {
                return false;
            }
            List<T> next = reader.read(cursor);
            page.clear();
            index = 0;
            if (next == null || next.isEmpty()) {
                exhausted = true;
                return false;
            }
            page.addAll(next);
            cursor = idOf.apply(next.get(next.size() - 1));
            if (next.size() < CompanionArchiveFormat.PAGE_SIZE) {
                exhausted = true;
            }
            return true;
        }

        @Override
        public String next() {
            if (!hasNext()) {
                throw new java.util.NoSuchElementException();
            }
            return MAPPER.writeValueAsString(toJson.apply(page.get(index++)));
        }
    }

    // ------------------------------------------------------------------ 文件工具

    private static void writeJson(Path file, Object value) throws IOException {
        Files.createDirectories(file.getParent());
        if (value == null) {
            // 缺省即"本机没有这一行"：写 null 比写空对象更容易被人工核对发现
            Files.writeString(file, "null", StandardCharsets.UTF_8);
            return;
        }
        Files.writeString(file, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value),
                StandardCharsets.UTF_8);
    }

    private static <T> T readJson(Path file, Class<T> type) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text == null || text.isBlank() || "null".equals(text.trim())) {
                return null;
            }
            return MAPPER.readValue(text, type);
        } catch (IOException | RuntimeException e) {
            throw new BizException(400, "档案包内容无法解析：" + file.getFileName() + "（" + e.getMessage() + "）");
        }
    }

    private static <T> T parseLine(String line, Class<T> type) {
        try {
            return MAPPER.readValue(line, type);
        } catch (RuntimeException e) {
            throw new BizException(400, "档案包内容行无法解析：" + e.getMessage());
        }
    }

    /** 把若干条 JSON 文本写成一行一条，返回行数 */
    private static long writeLines(Path file, Iterable<String> lines) throws IOException {
        Files.createDirectories(file.getParent());
        long count = 0;
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            for (String line : lines) {
                writer.write(line);
                writer.newLine();
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------------ 杂项

    private CompanionProfile required(long companionId) {
        return profiles.findById(companionId)
                .orElseThrow(() -> new BizException(404, "陪伴角色不存在：" + companionId));
    }

    private LocalDateTime nowAt(String timezone) {
        ZoneId zone = ZoneId.of(validTimezone(timezone));
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.nowEpochMilli()), zone);
    }

    private static String validTimezone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return "Asia/Shanghai";
        }
        String zone = timezone.trim();
        try {
            ZoneId.of(zone);
            return zone;
        } catch (RuntimeException e) {
            return "Asia/Shanghai";
        }
    }

    private static String text(LocalDateTime time) {
        return time == null ? null : time.toString();
    }

    private static String text(LocalDate date) {
        return date == null ? null : date.toString();
    }

    private static LocalDateTime dateTime(String text, LocalDateTime fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return LocalDateTime.parse(text.trim());
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    private static LocalDate localDate(String text, LocalDate fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    /** 产出方版本（仅诊断；读不到就空着，不阻断导出） */
    private static String producer() {
        Package pkg = CompanionArchiveService.class.getPackage();
        return pkg == null ? null : pkg.getImplementationVersion();
    }
}
