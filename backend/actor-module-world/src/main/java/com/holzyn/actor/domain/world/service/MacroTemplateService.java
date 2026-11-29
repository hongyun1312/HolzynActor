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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.config.MacroTemplate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.holzyn.actor.domain.world.service.MacroStateService;

/**
 * 宏观社会演化 · 世界观模板服务。
 * <p>职责：为项目解析宏观世界观模板（{@link MacroTemplate} 双维度：文明形态 × 力量体系）：
 * ① <b>自动推导</b>——从世界观设定文本关键词打分判定（仙/灵/修/法→仙侠修仙、武/侠/江湖→
 * 武侠高武、城/市/网络→现代都市、星舰/未来/能源→科幻未来，兜底默认模板）；
 * ② <b>项目覆盖</b>——手动覆盖模板 id（POST /macro/template）后固定使用（记录 source=manual）；
 * ③ 结果随 MacroState 持久化（templateId 字段入快照 JSON），进程内缓存。</p>
 * <p>作用面： / 农耕硬编码的重构入口——引擎内核保持参数化（核心资源/计价单位/社区名/
 * 季节联动强度/科技维度名/事件叙事/极端事件名/初始议题全部由模板注入），模板即语义。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MacroTemplateService {

    /**
     * 推导关键词权重表：模板 id → {关键词 → 权重}。
     *
     * <p><b>为什么有权重</b>：一个词对题材的判别力差别很大——「仙/丹/符/阵」几乎只出现在修仙世界，
     * 而「庙」「村」「镇」在普通乡镇里更常见。按命中个数等权统计时，一座有潮神庙的渔镇会被
     * 判成仙侠（命中「庙」1 次即与命中「仙」等价），宏观叙事随即开始写「灵植农艺/炼器工艺」。
     * 权重把强判别词与泛用词分开：强的 3 分，弱的 1 分。</p>
     *
     * <p><b>为什么把古代农耕也列进来</b>：它是「无超凡的日常世界」这一档的落点。此前没有任何
     * 关键词指向它，于是世界文本里只要没有仙/武/城/星，就一律落到默认的仙侠模板——
     * 那不是「没判出来」，而是判错。</p>
     */
    private static final Map<String, Map<String, Integer>> DERIVE_KEYWORDS = new LinkedHashMap<>();

    static {
        DERIVE_KEYWORDS.put(MacroTemplate.ID_XIANXIA, weights(
                "仙", 3, "灵", 3, "修", 3, "丹", 3, "符", 3, "阵", 3, "妖", 3, "魔", 3,
                "法术", 3, "真气", 3, "道", 2, "术", 1, "精", 1, "庙", 1));
        DERIVE_KEYWORDS.put(MacroTemplate.ID_WUXIA, weights(
                "武", 3, "侠", 3, "门派", 3, "帮派", 3, "江湖", 3, "内力", 3, "掌门", 2,
                "刀", 1, "剑", 1, "江", 1));
        DERIVE_KEYWORDS.put(MacroTemplate.ID_MODERN, weights(
                "公司", 3, "网络", 3, "手机", 3, "警察", 3, "政府", 3, "都市", 3,
                "现代", 2, "城", 1, "市", 1));
        DERIVE_KEYWORDS.put(MacroTemplate.ID_FUTURE, weights(
                "星", 3, "舰", 3, "未来", 3, "AI", 3, "赛博", 3, "宇宙", 3, "虚拟", 3,
                "能源", 2, "机器", 2));
        DERIVE_KEYWORDS.put(MacroTemplate.ID_ANCIENT, weights(
                "渔", 3, "农", 3, "耕", 2, "码头", 2, "帆", 2, "船", 2, "盐", 2, "集", 2,
                "铺", 2, "手艺", 2, "生计", 2, "乡", 2, "邻", 2, "镇", 1, "村", 1));
    }

    /** 构造权重行（{@code 词1,权1,词2,权2,…}；参数成对，奇数个时忽略末尾）。 */
    private static Map<String, Integer> weights(Object... pairs) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            m.put(String.valueOf(pairs[i]), ((Number) pairs[i + 1]).intValue());
        }
        return m;
    }

    /** 项目覆盖记录：projectId → {templateId, source}（进程内存态；MacroState.templateId 为持久化权威） */
    private final Map<Long, String[]> overrides = new ConcurrentHashMap<>();

    /** 模板全集（内置 5 套；启动一次构建） */
    public static Map<String, MacroTemplate> templates() {
        return MacroTemplate.builtins();
    }

    /** 模板全集（实例入口）。 */
    public Map<String, MacroTemplate> all() {
        return MacroTemplate.builtins();
    }

    /** 按 id 取模板（未知 id 回退默认模板 xianxia）。 */
    public MacroTemplate of(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            return MacroTemplate.builtins().get(MacroTemplate.DEFAULT_ID);
        }
        return MacroTemplate.builtins().getOrDefault(templateId.trim(),
                MacroTemplate.builtins().get(MacroTemplate.DEFAULT_ID));
    }

    /** 项目模板（优先覆盖 → 默认模板；推导仅在无覆盖时由状态初始化触发）。 */
    public MacroTemplate forProject(Long projectId) {
        if (projectId != null) {
            String[] ov = overrides.get(projectId);
            if (ov != null) {
                return of(ov[0]);
            }
        }
        return of(MacroTemplate.DEFAULT_ID);
    }

    /** 项目是否有手动覆盖（source=manual）。 */
    public boolean isManual(Long projectId) {
        String[] ov = projectId == null ? null : overrides.get(projectId);
        return ov != null && "manual".equals(ov[1]);
    }

    /**
     * 手动覆盖项目模板（POST /macro/template；持久化权威=MacroState.templateId，
     * 本方法由 MacroStateService 落快照，进程缓存同步）。
     *
     * @param projectId 项目 ID
     *
     * @param templateId 模板 id（未知 id → 400 由调用方校验）
     *
     * @return 生效的模板
     */
    public MacroTemplate override(Long projectId, String templateId) {
        MacroTemplate tpl = of(templateId);
        if (!tpl.id().equals(templateId)) {
            throw new IllegalArgumentException("未知模板 id: " + templateId);
        }
        overrides.put(projectId, new String[]{tpl.id(), "manual"});
        log.info("[宏观模板] 手动覆盖: project={} template={}", projectId, tpl.id());
        return tpl;
    }

    /** 清除覆盖（回自动推导；主要测试用）。 */
    public void clearOverride(Long projectId) {
        overrides.remove(projectId);
    }

    /**
     * 从世界观设定文本推导模板（加权关键词打分；无文本/全未命中 → 古代农耕，即「无超凡的日常世界」）。
     *
     * @param worldSetting 世界观设定文本（可空）
     *
     * @return 推导出的模板 id（恒非空）
     */
    public String deriveFromSetting(String worldSetting) {
        if (worldSetting == null || worldSetting.isBlank()) {
            return MacroTemplate.ID_ANCIENT;
        }
        String best = MacroTemplate.ID_ANCIENT;
        int bestScore = 0;
        for (Map.Entry<String, Map<String, Integer>> e : DERIVE_KEYWORDS.entrySet()) {
            int score = 0;
            for (Map.Entry<String, Integer> kw : e.getValue().entrySet()) {
                if (worldSetting.contains(kw.getKey())) {
                    score += kw.getValue();
                }
            }
            // 同分按声明顺序取先者：表序已把超凡题材放在前面，普通题材放在最后
            if (score > bestScore) {
                bestScore = score;
                best = e.getKey();
            }
        }
        return best;
    }

    /** 模板 VO（读接口/调试前端用）。 */
    public Map<String, Object> templateVO(MacroTemplate tpl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", tpl.id());
        m.put("name", tpl.name());
        m.put("civilization", tpl.civilization());
        m.put("power", tpl.power());
        m.put("coreResource", tpl.coreResource());
        m.put("currencyUnit", tpl.currencyUnit());
        m.put("priceUnit", tpl.priceUnit());
        m.put("communityName", tpl.communityName());
        m.put("seasonFactorScale", tpl.seasonFactorScale());
        m.put("techNames", tpl.techNames());
        m.put("extremeEventNames", tpl.extremeEventNames());
        m.put("initialIssues", tpl.initialIssues());
        return m;
    }
}
