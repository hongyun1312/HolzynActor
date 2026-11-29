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

package com.holzyn.actor.domain.worldstore;

/**
 * 「世界库此刻不可用」——请求落在世界内路径上，但没有世界处于挂载状态。
 *
 * <p><b>为什么必须有这个异常</b>：路由数据源原先在「未挂载」时一律回落到目录库，理由是
 * 启动到第一个世界被打开之间会让定时任务/SSE 心跳碰到数据库。但那条兜底对<b>世界内请求</b>
 * 是错的：目录库没有 {@code wld.*} schema，于是用户看到的是 500
 * {@code Schema "wld" not found}——像是数据库坏了，其实只是世界正在打开/关闭。
 * 现在把两种情况分开：后台线程照旧回落目录库；世界内请求明确失败，并且是<b>可重试</b>的 503。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
public class WorldUnavailableException extends RuntimeException {

    /** 给用户看的提示（短、可操作，不暴露库名/schema）。 */
    public static final String MESSAGE = "世界正在加载或切换，请稍后重试";

    public WorldUnavailableException() {
        super(MESSAGE);
    }

    public WorldUnavailableException(String detail) {
        super(detail == null || detail.isBlank() ? MESSAGE : detail);
    }
}
