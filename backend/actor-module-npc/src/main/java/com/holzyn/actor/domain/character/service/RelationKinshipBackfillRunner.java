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

package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.shared.port.project.WorldGatePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 存量亲属标签体检启动器（D38，domain/character）。
 *
 * <p>职责：世界挂载后扫一遍 {@code act.relation}，把「42 岁的林秀娘是 50 岁周先生的
 * 父女」这类年龄常识不成立的亲属标签降级成「同乡」，原标签与理由写进描述。</p>
 *
 * <p><b>为什么放在启动而不是入库</b>：入库守卫只挡新写入；错标一旦被记忆/提示词读过，
 * 就生成了「他是我爹」这样的下游污染。存量必须单独修一次。</p>
 *
 * <p>失败不阻断启动（幂等，下次启动重试）；未挂载世界时由 {@link WorldGatePort} 跳过
 * ——未挂载时默认路由是目录库，扫到的是索引表，绝不能改。</p>
 *
 * <p><b>为什么用 {@link ObjectProvider} 而不是 {@code @Autowired(required=false)} 字段</b>：
 * 字段注入会被 ArchUnit 冻结库记成新增违规（R03 只减不增），而 WorldGate 在纯单测里
 * 常常没有实现——构造器拿 ObjectProvider，两种情形一次解决。</p>
 */
@Slf4j
@Component
public class RelationKinshipBackfillRunner implements ApplicationRunner {

    /** 关系领域服务（体检的唯一写入口）。 */
    private final CharacterRelationService relationService;

    /** 世界闸门（未装配=直接跑，装配了=未挂载世界时跳过）。 */
    private final WorldGatePort worldGate;

    /**
     * 构造。
     *
     * @param relationService   关系领域服务
     *
     * @param worldGateProvider 世界闸门（可缺省）
     */
    public RelationKinshipBackfillRunner(CharacterRelationService relationService,
                                         ObjectProvider<WorldGatePort> worldGateProvider) {
        this.relationService = relationService;
        this.worldGate = worldGateProvider == null ? null : worldGateProvider.getIfAvailable();
    }

    /**
     * 启动时执行一次存量体检（幂等）。
     *
     * <p><b>为什么还要定时再跑</b>：真实启动顺序是「先起应用、再由用户点开世界」，
     * 启动这一刻世界往往还没挂载，{@link WorldGatePort} 会把本次跳过——只靠启动一次
     * 等于永远不跑（同目录下几个 backfill 运行器都有这个盲区）。补一条 5 分钟一次的
     * 维护任务：挂载后自然补上，未挂载时被闸门挡掉，代价只有一次空调用。</p>
     *
     * @param args 启动参数（未使用）
     */
    @Override
    public void run(ApplicationArguments args) {
        audit();
    }

    /** 定时补偿（世界挂载后才真正执行；幂等）。 */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0/5 * * * *")
    public void auditOnSchedule() {
        audit();
    }

    /** 统一入口：有闸门走闸门，没闸门直接跑。 */
    private void audit() {
        if (worldGate == null) {
            auditNow();
            return;
        }
        worldGate.tryMaintenance("RelationKinshipBackfillRunner.run", this::auditNow);
    }

    /** 体检实体（异常只告警，不影响启动）。 */
    private void auditNow() {
        try {
            int fixed = relationService.auditKinshipLabels();
            if (fixed > 0) {
                log.info("[关系体检] 存量亲属标签降级完成：{} 条", fixed);
            }
        } catch (Exception e) {
            log.warn("[关系体检] 存量亲属标签体检失败（不影响启动，下次启动重试）: {}", e.getMessage());
        }
    }
}
