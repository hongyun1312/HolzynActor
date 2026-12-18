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

package com.holzyn.actor.shared.dto.project;


/**
 * 开局供给结果（P127 {@code ItemProvisionPort.provision} 的返回）。
 *
 * <p>世界初始化向导要把「发了多少」写进工作流日志，所以结果必须出得来；
 * 但明细（谁拿到什么）属于 item 域内部，不在这里展开。</p>
 *
 * @param characters 覆盖的角色数
 *
 * @param locations  铺货的地点处数
 *
 * @param grants     实际发放笔数
 *
 * @param worn       直接穿上身的件数
 *
 * @param skipped    跳过原因（{@code null}=正常执行过）
 */
public record ProvisionReportView(
        int characters,
        int locations,
        int grants,
        int worn,
        String skipped) {

    /**
     * 是否什么都没做（用于日志降噪；与原 {@code ProvisionReport.noop()} 同口径）。
     *
     * @return true=无发放
     */
    public boolean noop() {
        return grants == 0;
    }
}
