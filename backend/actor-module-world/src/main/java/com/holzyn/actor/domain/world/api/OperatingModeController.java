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

package com.holzyn.actor.domain.world.api;

import com.holzyn.actor.domain.world.dto.ModeCapabilityMatrixView;
import com.holzyn.actor.domain.world.dto.OperatingModeSwitchDTO;
import com.holzyn.actor.domain.world.mode.OperatingModeService;
import com.holzyn.actor.shared.dto.ModeView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.OperatingModePort;
import com.holzyn.actor.shared.util.OperatingMode;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运行模式控制器：读当前模式、切换模式、取三模式能力矩阵。
 *
 * <p>三个端点覆盖「模式」这件事的全部对外面：一个要知道现在是什么模式与还差哪几项，
 * 一个要能切，一个要能拿到「切过去以后有什么」。矩阵单独成端点而不是并进模式视图，是因为它
 * <b>与项目无关</b>——它对所有世界是同一份数据，塞进项目视图会让前端每个项目拉一遍同样的常量。</p>
 *
 * <p>读写都走 {@link OperatingModePort}（唯一入口）：控制器不再自己拼「模式大概是什么」。
 * 写路径的归属校验由模式服务经世界时钟写入时的项目校验完成。</p>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OperatingModeController {

    /** 模式读写入口（契约面，与跨构件调用方走同一条路） */
    private final OperatingModePort operatingModePort;

    /** 模式领域服务（仅用于取能力矩阵：矩阵是常量表，不在契约面上） */
    private final OperatingModeService operatingModeService;

    /**
     * 当前运行模式。
     *
     * @param projectId 项目 ID
     *
     * @return 模式视图（mode / customized / capabilities / deviations）
     */
    @GetMapping("/worlds/{projectId}/operating-mode")
    public R<ModeView> view(@PathVariable("projectId") Long projectId) {
        return R.ok(operatingModePort.viewOf(projectId));
    }

    /**
     * 切换运行模式（写入该模式对应的整组底层开关）。
     *
     * @param projectId 项目 ID
     *
     * @param body 目标模式与确认位
     *
     * @return 切换后的模式视图
     */
    @PutMapping("/worlds/{projectId}/operating-mode")
    public R<ModeView> switchMode(@PathVariable("projectId") Long projectId,
                                  @RequestBody(required = false) OperatingModeSwitchDTO body) {
        if (body == null || body.mode() == null || body.mode().isBlank()) {
            throw new BizException(400, "请指定目标运行模式（world/chat/companion）");
        }
        OperatingMode target = OperatingMode.fromToken(body.mode())
                .orElseThrow(() -> new BizException(400,
                        "未知运行模式：" + body.mode() + "（取值 world/chat/companion）"));
        return R.ok(operatingModePort.switchMode(projectId, target, body.source(),
                Boolean.TRUE.equals(body.confirmThaw())));
    }

    /**
     * 三模式能力矩阵（前端裁剪入口与守卫的唯一来源）。
     *
     * @return 能力词表 + 每个模式的三态行
     */
    @GetMapping("/modes/capabilities")
    public R<ModeCapabilityMatrixView> capabilities() {
        return R.ok(operatingModeService.capabilityMatrix());
    }
}
