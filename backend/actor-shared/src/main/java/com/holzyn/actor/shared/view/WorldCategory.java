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

package com.holzyn.actor.shared.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 世界类别（固定八类，只能从中选）。
 *
 * <p>为什么要把 {@code genre} 从自由文本改成固定枚举：题材会作为 {@code {{genre}}} 注入到
 * 世界观生成、角色卡、故事规划、知识库同步等十余处提示词里，此前是用户自由填写，
 * 同一个「东方修仙」能被写成「仙侠 / 修仙 / 东方玄幻 / 练气大陆」，AI 每次拿到的题材语义都不稳定；
 * 也导致画廊无法按题材归类、世界之间没法比较。</p>
 *
 * <p>三套取值各有各的用处，别混用：{@link #code()} 是接口契约与前端取值（不随文案变化），
 * {@link #label()} 是落库值与归一结果（历史数据本来就是中文标签），
 * {@link #label(ContentLanguage)} 是给人看/给模型看的显示文本（随世界输出语言切换）。
 * 英文世界的题材此前一直是中文，因为契约只发了标签而没有语言维度。</p>
 *
 * <p>所属模块：domain/world（世界设定分类）</p>
 */
public enum WorldCategory {

    /** 奇幻（西幻 / 魔法 / 架空大陆） */
    FANTASY("qihuan", "奇幻", "Fantasy"),

    /** 科幻（太空 / 赛博 / 近未来） */
    SCI_FI("kehuan", "科幻", "Science fiction"),

    /** 都市（现代 / 校园 / 职场） */
    URBAN("dushi", "都市", "Urban"),

    /** 历史（古代 / 王朝 / 民国） */
    HISTORY("lishi", "历史", "Historical"),

    /** 末世（废土 / 灾变 / 生存） */
    POST_APOCALYPTIC("moshi", "末世", "Post-apocalyptic"),

    /** 仙侠（修仙 / 武侠 / 江湖） */
    XIANXIA("xianxia", "仙侠", "Xianxia"),

    /** 日常（治愈 / 田园 / 生活模拟） */
    SLICE_OF_LIFE("richang", "日常", "Slice of life"),

    /** 悬疑（推理 / 侦探 / 惊悚） */
    MYSTERY("xuanyi", "悬疑", "Mystery");

    private final String code;

    private final String label;

    private final String englishLabel;

    WorldCategory(String code, String label, String englishLabel) {
        this.code = code;
        this.label = label;
        this.englishLabel = englishLabel;
    }

    /** 稳定编码（前端取值 / 接口契约，不随文案变化） */
    public String code() {
        return code;
    }

    /** 中文标签（落库与中文提示词使用） */
    public String label() {
        return label;
    }

    /** 英文标签（英文世界的界面与提示词使用） */
    public String englishLabel() {
        return englishLabel;
    }

    /**
     * Label in the language the text is written in.
     *
     * @param language target language, null means the default (Chinese)
     *
     * @return the Chinese label, or the English one when the language is English
     */
    public String label(ContentLanguage language) {
        return ContentLanguage.EN_US == language ? englishLabel : label;
    }

    /** 全部中文标签（前端下拉与提示词选项清单复用） */
    public static List<String> labels() {
        List<String> out = new ArrayList<>(values().length);
        for (WorldCategory c : values()) {
            out.add(c.label);
        }
        return List.copyOf(out);
    }

    /**
     * Exact match on any of the three legal spellings: code, Chinese label, English label.
     *
     * <p>Deliberately exact, not {@link #normalize}: the caller already holds a value that came out of
     * the database or the API, and fuzzy keyword matching would silently rewrite free text that never
     * was a category (an imported world may still carry one).</p>
     *
     * @param labelOrCode code, Chinese label or English label; case-insensitive for Latin
     *
     * @return the matching category, or empty when the value is not one of the eight
     */
    public static Optional<WorldCategory> find(String labelOrCode) {
        if (labelOrCode == null || labelOrCode.isBlank()) {
            return Optional.empty();
        }
        String t = labelOrCode.trim();
        for (WorldCategory c : values()) {
            if (c.label.equals(t) || c.code.equalsIgnoreCase(t) || c.englishLabel.equalsIgnoreCase(t)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    /**
     * Contract value for a stored genre: the stable code when it is one of the eight.
     *
     * <p>Unknown values pass through unchanged, so an imported world that still carries free text is
     * not rewritten into a category it never had.</p>
     *
     * @param labelOrCode stored genre, may be null
     *
     * @return the code, the original value, or null/empty when there is nothing to map
     */
    public static String codeOf(String labelOrCode) {
        return find(labelOrCode).map(WorldCategory::code)
                .orElse(labelOrCode == null ? null : labelOrCode.trim());
    }

    /**
     * Rendered genre for prompts and derived text, in the language of the world.
     *
     * @param labelOrCode stored genre, may be null
     *
     * @param language    language of the text being built
     *
     * @return the label in that language; unknown values pass through unchanged
     */
    public static String labelOf(String labelOrCode, ContentLanguage language) {
        return find(labelOrCode).map(c -> c.label(language))
                .orElse(labelOrCode == null ? "" : labelOrCode.trim());
    }

    /** 按中文标签查找（严格相等） */
    public static Optional<WorldCategory> ofLabel(String label) {
        if (label == null || label.isBlank()) {
            return Optional.empty();
        }
        String t = label.trim();
        for (WorldCategory c : values()) {
            if (c.label.equals(t)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    /** 按编码查找 */
    public static Optional<WorldCategory> ofCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String t = code.trim();
        for (WorldCategory c : values()) {
            if (c.code.equalsIgnoreCase(t)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    /**
     * 把「任意历史写法」归一成固定标签。
     *
     * <p>历史数据是自由文本（如「仙侠」「治愈系小岛生活模拟 Demo」「东方修仙」），
     * 迁移与文件解析都用同一套关键字映射；映射不到返回空串，由前端提示用户重新选，
     * <b>不要</b>硬塞一个默认分类——猜错比空着更糟（会把仙侠世界当成奇幻去生成）。</p>
     *
 * <p>英文关键字是 补的：世界输出语言切到 {@code en-US} 之后，世界观生成按
     * 「输出语言」产出的题材是 {@code slice of life} 这类英文短语，只认中文关键字的映射表
     * 一律返回空串，落到保存链路就是 400 —— 英文世界因此在第一步就建不起来（实测）。</p>
     *
     * @param raw 原始题材文本（中文或英文）
     *
     * @return 固定标签；无法识别时返回空串
     */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String t = raw.trim();
        String lower = t.toLowerCase(java.util.Locale.ROOT);
        // 已经完全等于某个标签、编码或英文标签
        for (WorldCategory c : values()) {
            if (c.label.equals(t) || c.code.equalsIgnoreCase(t) || c.englishLabel.equalsIgnoreCase(t)) {
                return c.label;
            }
        }
        // 关键字命中顺序：先判特征最强的两类（仙侠 / 末世），再判宽泛的几类。
        // 中英关键字混排在同一行：英文世界与中文世界共用一份归一表，避免两套映射漂移。
        String[][] rules = {
                {"仙侠", "修仙", "修真", "武侠", "江湖", "宗门", "剑气", "内丹", "灵根",
                        "xianxia", "xiuxian", "cultivation", "wuxia", "immortal", "jian xia"},
                {"末世", "废土", "丧尸", "灾变", "末日", "辐射", "幸存者",
                        "post-apocalyptic", "post apocalyptic", "apocalypse", "wasteland", "zombie",
                        "end of the world"},
                {"奇幻", "魔法", "魔幻", "西幻", "幻想", "精灵", "龙与", "深渊", "异世界", "架空大陆",
                        "蒸汽朋克", "柴油朋克", "魔导",
                        "fantasy", "magic", "elf", "elves", "dragon", "otherworld", "steampunk",
                        "steam punk", "dieselpunk", "gaslamp", "sword and sorcery"},
                {"科幻", "赛博", "太空", "星际", "机甲", "未来", "人工智能", "飞船", "克隆",
                        "sci-fi", "science fiction", "cyberpunk", "space opera", "starship", "mecha",
                        "android", "dystopian", "robot"},
                {"悬疑", "推理", "侦探", "恐怖", "惊悚", "诡秘", "密室", "克苏鲁",
                        "mystery", "detective", "thriller", "horror", "suspense", "noir", "cthulhu"},
                {"历史", "古代", "王朝", "中世纪", "民国", "战国", "宫廷", "朝堂",
                        "historical", "history", "dynasty", "medieval", "ancient", "victorian",
                        "renaissance"},
                {"日常", "治愈", "休闲", "田园", "生活模拟", "慢生活", "小镇", "海岛", "岛屿", "海滨", "咖啡",
                        "slice of life", "cozy", "pastoral", "slow living", "small town", "seaside",
                        "island", "village", "cafe", "cottagecore", "wholesome"},
                {"都市", "现代", "校园", "职场", "言情", "青春", "城市", "公寓",
                        "urban", "modern", "campus", "school life", "workplace", "romance", "city",
                        "apartment"},
        };
        WorldCategory[] order = {XIANXIA, POST_APOCALYPTIC, FANTASY, SCI_FI, MYSTERY, HISTORY, SLICE_OF_LIFE, URBAN};
        for (int i = 0; i < rules.length; i++) {
            for (String key : rules[i]) {
                if (lower.contains(key)) {
                    return order[i].label;
                }
            }
        }
        return "";
    }

    /**
     * 校验并归一（保存链路用）。
     *
     * @param raw 提交的题材
     *
     * @return 固定标签
     *
     * @throws IllegalArgumentException 不在固定八类内（调用方转 400）
     */
    public static String require(String raw) {
        String normalized = normalize(raw);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("世界类别只能是以下八类之一：" + String.join(" / ", labels()));
        }
        return normalized;
    }

    /**
     * Narrows a machine-written genre and keeps the current label when it cannot.
     *
     * A form may answer with 400 and ask the user to pick again. World generation may not: the
     * world already exists and the six dimensions are already paid for, so one wording outside the
     * eight labels would abandon the whole run - a steampunk world died this way on confirm.
     * Keeping the stored label is the lesser loss; guessing a category is worse than a blank.
     *
     * @param raw     genre text written by the model
     *
     * @param current label the world already carries, may be null
     *
     * @return the narrowed label, or {@code current} when nothing matched
     */
    public static String narrowOrKeep(String raw, String current) {
        if (raw == null || raw.isBlank()) {
            return current;
        }
        String normalized = normalize(raw);
        return normalized.isEmpty() ? current : normalized;
    }
}
