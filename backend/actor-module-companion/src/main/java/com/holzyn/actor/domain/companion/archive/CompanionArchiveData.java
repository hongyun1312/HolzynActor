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

/**
 * 陪伴档案包内的数据结构（{@code companion/*.json} 的字段契约）。
 *
 * <p><b>为什么用独立 DTO 而不是直接序列化实体</b>：实体随库结构演进，字段改名/换类型是常态；
 * 档案包却是用户手里会长期保存、跨版本导入的文件。把包格式钉在这些 record 上，实体怎么改都不会
 * 悄悄改变用户文件；需要改包格式时必须显式改这里并升 {@link CompanionArchiveFormat#CONTENT_VERSION}。</p>
 *
 * <p><b>为什么时间全用字符串</b>：ISO-8601 文本在不同机器、不同 Jackson 版本下读写一致，
 * 而 {@code LocalDateTime} 的二进制形态依赖模块注册与精度设置——档案要能被人打开看，也要能十年后
 * 还能读回来。</p>
 *
 * <p><b>主键只作包内引用</b>：{@code id} 是导出那台机器的主键，导入时一律重新生成；它唯一的作用是
 * 让线程、消息、惦记之间在包内互相指向（如 {@code summaryUptoMessageId}）。</p>
 *
 * <p>所属模块：domain/companion（陪伴域）</p>
 */
public final class CompanionArchiveData {

    private CompanionArchiveData() {
    }

    /**
     * 角色主档。
     *
     * @param companionUid 跨设备稳定身份（导入幂等依据）
     * @param projectId    导出时所属项目（跨设备参考值；导入不还原，见服务说明）
     * @param name         她的名字
     * @param callSign     她怎么称呼用户
     * @param avatarUrl    头像地址（本地路径 / base64 / URL 原样保存）
     * @param templateKey  人设模板键
     * @param personaJson  人设档案 JSON
     * @param systemPrompt 补充设定
     * @param timezone     她的本地时区
     * @param status       状态（1 在读 / 0 软删）
     * @param createdAt    创建时间（她的本地时间，ISO-8601）
     * @param updatedAt    更新时间（ISO-8601）
     */
    public record Profile(String companionUid, Long projectId, String name, String callSign, String avatarUrl,
                          String templateKey, String personaJson, String systemPrompt, String timezone,
                          Integer status, String createdAt, String updatedAt) {
    }

    /**
     * 作息。
     *
     * @param weekdayWake  工作日起床（HH:mm）
     * @param weekdaySleep 工作日入睡（HH:mm）
     * @param weekendWake  周末起床（HH:mm）
     * @param weekendSleep 周末入睡（HH:mm）
     * @param holidayAware 是否节假日感知
     * @param sleepPolicy  睡着时的策略
     */
    public record Schedule(String weekdayWake, String weekdaySleep, String weekendWake, String weekendSleep,
                           Boolean holidayAware, String sleepPolicy) {
    }

    /**
     * 状态（心情基线 / 瞬态情绪 / 精力 / 亲密度 / 作息相位）。
     *
     * @param mood             心情基线（0–100）
     * @param dimsJson         瞬态情绪 JSON
     * @param energy           精力（0–1）
     * @param intimacy         亲密度（0–1）
     * @param phase            作息相位
     * @param wokenAt          最近被吵醒时刻
     * @param lastTickEpochMs  上次个人层节拍（Unix 毫秒）
     * @param lastDecayEpochMs 上次心情回归计算（Unix 毫秒）
     * @param updatedAt        更新时间
     */
    public record State(Integer mood, String dimsJson, Double energy, Double intimacy, String phase,
                        String wokenAt, Long lastTickEpochMs, Long lastDecayEpochMs, String updatedAt) {
    }

    /**
     * 对话线程（含上下文压缩水位）。
     *
     * @param id                    导出机上的线程主键（包内引用）
     * @param localDate             所属本地日（YYYY-MM-DD）
     * @param title                 标题
     * @param messageCount          消息条数
     * @param lastMessageAt         最后一条消息时刻
     * @param closedAt              关闭时刻
     * @param createdAt             创建时间
     * @param summaryText           更早对话的压缩摘要
     * @param summaryUptoMessageId  摘要覆盖到的最后一条消息（包内消息 id）
     * @param summaryAt             最近压缩时刻
     * @param lastPromptTokens      最近一次输入 token 数
     * @param lastPromptTokensAt    采样时刻
     */
    public record Thread(Long id, String localDate, String title, Integer messageCount, String lastMessageAt,
                         String closedAt, String createdAt, String summaryText, Long summaryUptoMessageId,
                         String summaryAt, Integer lastPromptTokens, String lastPromptTokensAt) {
    }

    /**
     * 一条消息。
     *
     * @param id            导出机上的消息主键（包内引用）
     * @param threadId      所属线程（包内线程 id）
     * @param role          方向：user / companion
     * @param content       正文
     * @param segmentsJson  分段发送的片段与时间戳（JSON 数组）
     * @param proactive     是否她主动发出
     * @param proactiveKind 主动类型
     * @param readAt        用户读到的时刻
     * @param moodSnapshot  发送时的心情快照
     * @param createdAt     创建时间
     */
    public record Message(Long id, Long threadId, String role, String content, String segmentsJson,
                          Boolean proactive, String proactiveKind, String readAt, String moodSnapshot,
                          String createdAt) {
    }

    /**
     * 长期记忆。
     *
     * @param id         导出机主键
     * @param kind       类别：about_user / about_self / topic
     * @param content    正文
     * @param importance 重要度（1–5）
     * @param source     来源：chat / manual / diary / world
     * @param scope      分域标签（空=陪伴空间；world:{projectId}=某个世界内）
     * @param createdAt  创建时间
     */
    public record Memory(Long id, String kind, String content, Integer importance, String source,
                         String scope, String createdAt) {
    }

    /**
     * 日记。
     *
     * @param id            导出机主键
     * @param localDate     哪一天（YYYY-MM-DD）
     * @param content       第一人称正文
     * @param moodSummary   当天心情摘要
     * @param memoryWritten 是否已写进长期记忆
     * @param createdAt     生成时间
     */
    public record Diary(Long id, String localDate, String content, String moodSummary, Boolean memoryWritten,
                        String createdAt) {
    }

    /**
     * 心情变化记录。
     *
     * @param id         导出机主键
     * @param mood       变化后的基调
     * @param delta      本次变化
     * @param dimsJson   瞬态情绪变化 JSON
     * @param reason     她心里的一句话
     * @param source     来源：chat / event / manual
     * @param confidence 判定置信度
     * @param createdAt  记录时间
     */
    public record MoodLog(Long id, Integer mood, Integer delta, String dimsJson, String reason, String source,
                          Integer confidence, String createdAt) {
    }

    /**
     * 她自己的时间（笔记 / 独白）。
     *
     * @param id         导出机主键
     * @param topic      主题
     * @param summary    正文
     * @param sourceKind 来源：knowledge / interest / memory / monologue
     * @param shared     是否已经分享过
     * @param createdAt  记录时间
     */
    public record Note(Long id, String topic, String summary, String sourceKind, Boolean shared, String createdAt) {
    }

    /**
     * 惦记与提醒。
     *
     * @param id              导出机主键
     * @param kind            owner 用户要求 / care 她自己惦记
     * @param content         要说的那件事
     * @param dueAt           到点时刻
     * @param status          pending / done / cancelled
     * @param sourceMessageId 从哪条消息认出来的（包内消息 id）
     * @param postponeCount   被推迟次数
     * @param createdAt       创建时间
     * @param updatedAt       更新时间
     */
    public record Commitment(Long id, String kind, String content, String dueAt, String status,
                             Long sourceMessageId, Integer postponeCount, String createdAt, String updatedAt) {
    }

    /**
     * 入场关系留档（只导出不导入：它指向世界库主键，跨设备后已不存在）。
     *
     * @param projectId 世界（项目）ID
     * @param status    present / left
     * @param enteredAt 最近入场时刻
     * @param leftAt    最近离场时刻
     * @param updatedAt 更新时间
     */
    public record WorldLink(Long projectId, String status, String enteredAt, String leftAt, String updatedAt) {
    }

    /**
     * 线程文件（{@code threads.json}）。
     *
     * <p>为什么列表要包一层对象而不是裸数组：加上字段名（{@code threads}）后，包内文件用任意
     * 编辑器打开都能自解释，也允许后续在同一文件里加普通元信息（如导出版本）。</p>
     *
     * @param threads 线程列表
     */
    public record Threads(java.util.List<Thread> threads) {
    }

    /**
     * 记忆文件（{@code memories.json}）。
     *
     * @param memories 记忆列表
     */
    public record Memories(java.util.List<Memory> memories) {
    }

    /**
     * 日记文件（{@code diaries.json}）。
     *
     * @param diaries 日记列表
     */
    public record Diaries(java.util.List<Diary> diaries) {
    }

    /**
     * 笔记文件（{@code notes.json}）。
     *
     * @param notes 笔记列表
     */
    public record Notes(java.util.List<Note> notes) {
    }

    /**
     * 惦记文件（{@code commitments.json}）。
     *
     * @param commitments 惦记列表
     */
    public record Commitments(java.util.List<Commitment> commitments) {
    }

    /**
     * 入场关系文件（{@code world-links.json}）。
     *
     * @param worldLinks 入场关系列表
     */
    public record WorldLinks(java.util.List<WorldLink> worldLinks) {
    }
}
