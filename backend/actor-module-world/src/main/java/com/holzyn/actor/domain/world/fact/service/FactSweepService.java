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

package com.holzyn.actor.domain.world.fact.service;

import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.domain.world.fact.model.FactAuthority;
import com.holzyn.actor.domain.world.fact.model.FactCommand;
import com.holzyn.actor.domain.world.fact.repository.ActorWorldFactRepository;
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.port.world.FactDecayHook;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 事实小时 sweep（世界引擎 ②-e2 调用）。
 *
 * <p>职责分两段：</p>
 * <ol>
 *   <li><b>先判履行（D33）</b>：当小时到期、类型为 {@code contract} 的事实，先看承诺人
 *   在承诺成立之后到底做没做；做到了写 {@code fulfilled}（带行动证据），没做到才交给
 *   下一步过期。</li>
 *   <li><b>再扫过期</b>：其余到期事实由 {@link WorldFactService#sweepExpired} 置
 *   {@code expired} 并发 fact 过期事件；随后调用可选的 {@link FactDecayHook}
 *   （当前无物品域，列表为空）。</li>
 * </ol>
 *
 * <p><b>为什么「履行」放在 sweep 而不是对话抽取里</b>：抽取发生在「说」的那一刻，
 * 那时承诺还没有机会被兑现；而 sweep 每小时跑一次，看得到承诺人此后所有的行动流水。
 * 判定本身在 {@link ContractFulfilmentJudge}，本类只负责取数与落库。</p>
 *
 * <p>零 AI；每个钩子单独 try/catch，坏钩子不阻断契约到期；履行判定失败一律降级为
 * 「照旧过期」（宁可少记一次履行，不把没做的事记成做完了）。</p>
 */
@Slf4j
@Service
public class FactSweepService {

    /** 事实状态：生效中（仓库查询口径，集中一处避免字面量散落）。 */
    private static final String STATUS_ACTIVE = "active";

    /** 契约类事实类型。 */
    private static final String TYPE_CONTRACT = "contract";

    /** 无创建时刻时的兜底回看条数（取最近 N 条行动当证据）。 */
    private static final int FALLBACK_RECENT_ACTIONS = 20;

    private final WorldFactService worldFactService;

    /** 到期契约的取数仓库（履行判定的对象）。 */
    private final ActorWorldFactRepository factRepository;

    /** 承诺人的行动流水（履行证据）；未装配时跳过履行判定，照旧只做过期。 */
    private final ActionLogPort actionLogPort;

    /** 扩展钩子（为空；物品域实现后自动注入，无需改本类）。 */
    @Autowired(required = false)
    private List<FactDecayHook> decayHooks;

    /**
     * 构造。
     *
     * <p>构造器从 1 参扩到 3 参是 D33 的必要改动：履行判定要读「到期契约」与
     * 「承诺人的行动」，两者都是本类新增的取数职责；构造点只有本类与
     * {@code FactSweepServiceTest} 两处，已同步更新。</p>
     *
     * @param worldFactService 事实写入口（expire/fulfill 的唯一写者）
     *
     * @param factRepository   事实仓库（只读：取到期契约）
     *
     * @param actionLogPort    行动流水（只读：取承诺人的行动证据）
     */
    public FactSweepService(WorldFactService worldFactService,
                            ActorWorldFactRepository factRepository,
                            ActionLogPort actionLogPort) {
        this.worldFactService = worldFactService;
        this.factRepository = factRepository;
        this.actionLogPort = actionLogPort;
    }

    /**
     * 每游戏小时边界执行一次。
     *
     * @param projectId  项目/世界 ID
     *
     * @param gameSecond 当前游戏秒（整点）
     */
    public void hourly(Long projectId, long gameSecond) {
        if (projectId == null) {
            return;
        }
        int fulfilled = fulfilDueContracts(projectId, gameSecond);
        worldFactService.sweepExpired(projectId, gameSecond);
        if (fulfilled > 0) {
            log.info("[事实sweep] 承诺履行：project={} 本次认定 {} 条 @gs={}", projectId, fulfilled, gameSecond);
        }
        if (decayHooks == null || decayHooks.isEmpty()) {
            return;
        }
        for (FactDecayHook hook : decayHooks) {
            if (hook == null) {
                continue;
            }
            try {
                hook.onHour(projectId, gameSecond);
            } catch (Exception e) {
                log.warn("[事实sweep] 腐坏钩子失败（隔离继续）: project={} hook={} : {}",
                        projectId, hook.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    /**
     * 对「当小时到期」的契约逐条判履行。
     *
     * <p><b>只判 {@code contract}</b>：其余类型（库存/物件/官职…）的到期就是到期，
     * 没有「做完」这种语义，硬套会让 {@code fulfilled} 变成一个谁都能写的状态。</p>
     *
     * @param projectId  项目/世界 ID
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 判定为履行的条数
     */
    private int fulfilDueContracts(Long projectId, long gameSecond) {
        if (factRepository == null || actionLogPort == null) {
            return 0;
        }
        List<ActorWorldFact> due;
        try {
            due = factRepository
                    .findByProjectIdAndStatusAndValidToGameSecondLessThanEqualOrderByIdAsc(
                            projectId, STATUS_ACTIVE, gameSecond);
        } catch (RuntimeException e) {
            log.warn("[事实sweep] 到期契约查询失败（跳过履行判定，照旧过期）: project={} : {}",
                    projectId, e.getMessage());
            return 0;
        }
        if (due == null || due.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (ActorWorldFact fact : due) {
            if (fact == null || !TYPE_CONTRACT.equals(fact.getFactType())) {
                continue;
            }
            try {
                if (fulfilOne(fact, projectId, gameSecond)) {
                    count++;
                }
            } catch (RuntimeException e) {
                // 单条失败不影响同批其他契约，也不阻断后面的过期扫描
                log.warn("[事实sweep] 履行判定失败（按未履行处理）: factKey={} : {}",
                        fact.getFactKey(), e.getMessage());
            }
        }
        return count;
    }

    /**
     * 单条契约的履行判定与落库。
     *
     * @param fact       到期契约
     *
     * @param projectId  项目/世界 ID
     *
     * @param gameSecond 当前游戏秒
     *
     * @return true=已判定履行并落库
     */
    private boolean fulfilOne(ActorWorldFact fact, Long projectId, long gameSecond) {
        String promisor = ContractFulfilmentJudge.promisorOf(fact.getAttributesJson());
        Long actorId = NpcRefs.idOf(promisor);
        if (actorId == null) {
            // D33 真机验证的教训：这条分支以前是静默 return false，于是「契约到期了但没判履行」
            // 和「契约根本没有当事人」在日志里长得一模一样——实测第一批探针就因为
            // attributes_json 缺了带引号的 parties 键而全部静默过期，排查时无从下手。
            log.warn("[事实sweep] 承诺人无法解析，按未履行处理: factKey={} parties={}",
                    fact.getFactKey(), promisor);
            return false;
        }
        Optional<String> evidence = ContractFulfilmentJudge.match(
                fact.getStateText(), actionTextsSince(actorId, fact.getCreatedAt()));
        if (evidence.isEmpty()) {
            return false;
        }
        FactCommand cmd = new FactCommand(projectId, fact.getFactType(), fact.getFactKey(),
                fact.getName(), fact.getStateText(), fact.getAttributesJson(), fact.getLocationId(),
                fact.getLocationName(), fact.getVisibility(), FactAuthority.BRAIN,
                fact.getValidFromGameSecond(), fact.getValidToGameSecond(), gameSecond,
                promisor, fact.getSourceEventId(), null, null);
        worldFactService.fulfill(cmd, "行动印证：" + evidence.get());
        log.info("[事实sweep] 承诺已履行: factKey={} 承诺人={} 证据={}", fact.getFactKey(), promisor, evidence.get());
        return true;
    }

    /**
     * 承诺成立之后的行动文本（新→旧，遇到早于承诺落库时刻即停）。
     *
     * <p><b>为什么按墙钟筛</b>：{@code actor_action_log} 的 {@code game_second} 由落库监听器
     * 填充、端口视图里没有这一列，而事实行的 {@code created_at} 与行动的 {@code log_time}
     * 同为墙钟——两端同一把尺子，窗口才可比。窗口内最多一次加载一个角色的流水，
     * 且只在「当小时有到期契约」时发生，代价可以接受。</p>
     *
     * @param actorId 承诺人角色 ID
     *
     * @param since   承诺落库时刻（可空=只看最近若干条）
     *
     * @return 行动文本列表（新→旧）
     */
    private List<String> actionTextsSince(Long actorId, LocalDateTime since) {
        List<ActionLogView> logs;
        try {
            logs = actionLogPort.logsOfCharacter(actorId);
        } catch (RuntimeException e) {
            log.warn("[事实sweep] 行动流水读取失败（跳过履行判定）: actor={} : {}", actorId, e.getMessage());
            return List.of();
        }
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }
        List<String> texts = new ArrayList<>();
        for (ActionLogView row : logs) {
            if (row == null) {
                continue;
            }
            if (since != null && row.logTime() != null && row.logTime().isBefore(since)) {
                break;
            }
            String text = row.summary() == null || row.summary().isBlank() ? row.detail() : row.summary();
            if (text != null && !text.isBlank()) {
                texts.add(text);
            }
            if (since == null && texts.size() >= FALLBACK_RECENT_ACTIONS) {
                break;
            }
        }
        return texts;
    }
}
