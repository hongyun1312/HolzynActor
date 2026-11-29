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

package com.holzyn.actor.domain.companion.chat;

import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.life.CompanionLifeService;
import com.holzyn.actor.domain.companion.plugin.CompanionAvailability;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.domain.companion.space.CompanionViewMapper;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.support.sse.SseLifecycle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 陪伴对话接口：发送（SSE 节奏推送）、历史、已读、重说、换会话。
 *
 * <p><b>为什么发送是 SSE 而不是一次普通 POST</b>：她的回复不是"一次返回一段文字"，而是
 * 「收到 → 看到了 → 正在输入（等一会儿）→ 一行 → 停一下 → 一行 → 完成」。这些时刻本身就是产品的一部分；
 * 用一个最终结果回包，前端只能自己编一套假动画，而节奏参数（字数、相位、倍率）全在后端。</p>
 *
 * <p><b>为什么历史要带分段</b>：刷新之后若把三段合成一段，"她刚才连发三条"的观感就永远丢了。</p>
 *
 * <p><b>为什么重说跳过节奏</b>：重说的用户已经在等结果，再让他按字数等一遍是折磨。重说是订正，不是重演。</p>
 */
@RestController
@RequestMapping("/api/companions/{companionId}")
public class CompanionChatController {

    private static final Logger log = LoggerFactory.getLogger(CompanionChatController.class);

    /** 历史默认条数。 */
    private static final int DEFAULT_LIMIT = 30;

    /** 历史最大条数（防止一次把整段关系读进内存）。 */
    private static final int MAX_LIMIT = 200;

    private final CompanionAvailability availability;
    private final CompanionChatService chatService;
    private final CompanionMessageService messages;
    private final CompanionProfileService profiles;
    private final CompanionLifeService life;
    private final SseLifecycle sse;

    /**
     * 推送线程池：一轮对话必须在 {@code SseEmitter} 返回给容器<b>之后</b>才执行。
     *
     * <p>为什么不能像普通接口那样在方法里跑完再返回：{@code SseEmitter} 在返回给容器之前没有完成
     * 初始化，这期间 {@code send} 只是把事件暂存起来，等初始化后才一次性写出。结果是「已读 → 正在输入
     * → 分段」全挤在同一毫秒到达，按字数等待与分段停顿全部失效——节奏是这一轮对话的产品价值本身，
     * 不能在传输层被抹平。</p>
     */
    private final ExecutorService pushExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public CompanionChatController(CompanionAvailability availability,
                                   CompanionChatService chatService,
                                   CompanionMessageService messages,
                                   CompanionProfileService profiles,
                                   CompanionLifeService life,
                                   SseLifecycle sse) {
        this.availability = availability;
        this.chatService = chatService;
        this.messages = messages;
        this.profiles = profiles;
        this.life = life;
        this.sse = sse;
    }

    /**
     * 发一句话（SSE：ack → read → typing → segment×N → done）。
     *
     * @param companionId 角色 ID
     *
     * @param body 请求体（{@code content}）
     *
     * @return SSE 发射器
     */
    @PostMapping(value = "/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter send(@PathVariable Long companionId,
                           @RequestBody(required = false) SendRequest body) {
        availability.requireEnabled();
        SseEmitter emitter = sse.create(0L, 0L, null);
        String content = body == null ? null : body.content();
        pushExecutor.execute(() -> {
            try {
                chatService.chat(companionId, content, (event, data) -> sse.send(emitter, event, data));
                emitter.complete();
            } catch (BizException e) {
                sse.fail(emitter, e.getMessage());
            } catch (RuntimeException e) {
                log.warn("[companion] 对话异常：companion={} : {}", companionId, e.getMessage());
                sse.fail(emitter, "对话处理失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
            }
        });
        return emitter;
    }

    /**
     * 历史消息（按时间正序）。
     *
     * @param companionId 角色 ID
     *
     * @param threadId 线程 ID（缺省取当前线程）
     *
     * @param beforeId 只取这条之前的消息（向上翻页）
     *
     * @param limit 条数（默认 30，上限 200）
     *
     * @return 消息列表
     */
    @GetMapping("/messages")
    public R<List<CompanionMessageView>> history(@PathVariable Long companionId,
                                                 @RequestParam(required = false) Long threadId,
                                                 @RequestParam(required = false) Long beforeId,
                                                 @RequestParam(required = false) Integer limit) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        LocalDateTime nowLocal = CompanionViewMapper.localOf(profile, nowMs);
        long resolvedThreadId = threadId == null
                ? messages.ensureThread(companionId, life.localDayOf(profile, nowMs), nowLocal).getId()
                : threadId;
        int size = limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(MAX_LIMIT, limit));
        List<CompanionMessageView> views = new ArrayList<>();
        for (CompanionMessage message : messages.threadHistory(resolvedThreadId, beforeId, size)) {
            views.add(toView(profile, message));
        }
        return R.ok(views);
    }

    /**
     * 已读回执（把这条及之前的她的消息标成已读）。
     *
     * @param companionId 角色 ID
     *
     * @param messageId 已读到的消息 ID
     *
     * @return 本次标记的条数
     */
    @PostMapping("/messages/{messageId}/read")
    public R<Map<String, Object>> read(@PathVariable Long companionId, @PathVariable Long messageId) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        int marked = messages.markRead(companionId, messageId, CompanionViewMapper.localOf(profile, nowMs));
        return R.ok(Map.of("marked", marked, "unread", messages.unread(companionId)));
    }

    /**
     * 重说（丢弃她最后一条回复并重新生成，SSE）。
     *
     * @param companionId 角色 ID
     *
     * @return SSE 发射器
     */
    @PostMapping(value = "/regenerate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter regenerate(@PathVariable Long companionId) {
        availability.requireEnabled();
        SseEmitter emitter = sse.create(0L, 0L, null);
        pushExecutor.execute(() -> {
            try {
                chatService.regenerate(companionId, (event, data) -> sse.send(emitter, event, data));
                emitter.complete();
            } catch (BizException e) {
                sse.fail(emitter, e.getMessage());
            } catch (RuntimeException e) {
                log.warn("[companion] 重说异常：companion={} : {}", companionId, e.getMessage());
                sse.fail(emitter, "重说失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
            }
        });
        return emitter;
    }

    /**
     * 换一个新会话（当天再开一条线程）。
     *
     * @param companionId 角色 ID
     *
     * @return 新线程 ID
     */
    @PostMapping("/threads/new")
    public R<Map<String, Object>> newThread(@PathVariable Long companionId) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        CompanionThread thread = messages.newThread(companionId, life.localDayOf(profile, nowMs),
                CompanionViewMapper.localOf(profile, nowMs));
        return R.ok(Map.of("threadId", thread.getId(), "localDate", String.valueOf(thread.getLocalDate())));
    }

    private CompanionMessageView toView(CompanionProfile profile, CompanionMessage message) {
        List<CompanionMessageView.Segment> segments = new ArrayList<>();
        for (CompanionJson.Segment segment : CompanionJson.readSegments(message.getSegmentsJson())) {
            segments.add(new CompanionMessageView.Segment(segment.text(), segment.atEpochMilli()));
        }
        long readAt = CompanionViewMapper.epochOf(profile, message.getReadAt());
        return new CompanionMessageView(message.getId(), message.getThreadId(), message.getRole(),
                message.getContent(), segments, message.isProactive(), readAt, message.getMoodSnapshot(),
                CompanionViewMapper.epochOf(profile, message.getCreatedAt()));
    }

    /**
     * 发送请求体。
     *
     * @param content 用户输入
     */
    public record SendRequest(String content) {
    }
}
