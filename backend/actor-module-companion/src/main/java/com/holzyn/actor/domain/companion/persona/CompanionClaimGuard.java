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

package com.holzyn.actor.domain.companion.persona;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「你说过……」这类断言的证据校验。
 *
 * <p><b>为什么要做确定性校验，而不是再写一条提示词</b>：实测在提示词已经写明"不编造、记忆里没写的
 * 不要补"的前提下，她仍然说出过「你说过小时候停电，缩在被子里不敢动」——那句话在 48 轮用户输入里
 * 一个字都没有。提示词能降低概率，但降不到零；而这类谎话的伤害是单向的：用户会开始怀疑她说的
 * 每一句"我记得"。所以断言必须过一道可核对的闸门：能在这轮上下文里找到落脚点才允许说。</p>
 *
 * <p><b>为什么只拦「引用他」的断言</b>：她的天气、她的心情、她编的一句玩笑都不需要证据——那是她的
 * 生活。需要证据的只有一类：把某件事说成"你告诉过我"。这也让误杀面足够小：没有引用标记的句子
 * 一律放行。</p>
 *
 * <p><b>为什么用最长公共子串而不是分词</b>：中文没有空格，分词器要么带词典要么带模型，两者都不该
 * 被一个插件拖进来。子串匹配对"她说的是不是他真说过的话"这个判断足够：真正的复述总会带上一段
 * 原话（两个字以上的实词），而编造的细节找不到这样的片段。两字片段只在不是高频虚词时才算数
 * （{@link #GENERIC}），否则「今天」这种词会让任何断言都"有证据"。</p>
 *
 * <p><b>为什么命中就整段丢掉，而不是改写</b>：改写需要第二次模型调用（再花一次钱、再多一次编造的
 * 机会）。分段回复里丢掉一句仍然是一句完整的话，用户看到的是"这句她没说"，而不是"她说了句假的"。</p>
 */
public final class CompanionClaimGuard {

    /** 断言标记：把某件事归因于"你说过"。 */
    private static final Pattern CLAIM = Pattern.compile(
            "(?:你|您)(?:之前|上次|以前|刚刚|刚才)?(?:说过|讲过|提过|提到过|告诉我|跟我说过|和我说过)");

    /** 断言片段的最大长度（到句读为止；再长就不是一句断言，而是一段转述）。 */
    private static final int CLAIM_MAX_CHARS = 60;

    /** 足以证明"他真说过"的最短原话片段（两字即可，但必须是实词，见 {@link #GENERIC}）。 */
    private static final int SUPPORT_MIN_CHARS = 2;

    /** 两字片段里不算证据的高频虚词（命中它们等于没有证据）。 */
    private static final Set<String> GENERIC = Set.of(
            "今天", "明天", "昨天", "现在", "时候", "知道", "觉得", "我们", "他们", "自己", "什么",
            "怎么", "一个", "这个", "那个", "就是", "不是", "可以", "没有", "真的", "有点", "还是",
            "已经", "因为", "所以", "但是", "如果", "这样", "那样", "一起", "一直", "其实", "应该");

    private CompanionClaimGuard() {
    }

    /**
     * 找出第一句没有证据的「你说过……」断言。
     *
     * <p>参与比对的是<b>标记之后的内容</b>（"你说过"本身不算证据，否则她上一轮说过同一句话
     * 就会变成这一轮的根据）。</p>
     *
     * @param text     待检查的正文（一段回复、一篇日记、一条记忆）
     *
     * @param evidence 可核对的原话（他说过的话 + 她记得的事；可空）
     *
     * @return 命中的断言原文（含标记）；全部有据或没有断言时为空串
     */
    public static String firstUnsupportedClaim(String text, String evidence) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String source = evidence == null ? "" : evidence;
        Matcher matcher = CLAIM.matcher(text);
        while (matcher.find()) {
            Claim claim = claimAt(text, matcher.start(), matcher.end());
            if (claim.body().isEmpty()) {
                continue;
            }
            if (supportOf(claim.body(), source) < SUPPORT_MIN_CHARS) {
                return claim.full();
            }
        }
        return "";
    }

    /**
     * 从断言起点截到句读：断言的内容通常就在标记之后那一句里。
     *
     * @param text      正文
     *
     * @param start     标记起点
     *
     * @param markerEnd 标记终点（内容从这里开始）
     *
     * @return 断言（整句 + 去掉标记后的内容）
     */
    private static Claim claimAt(String text, int start, int markerEnd) {
        int end = Math.min(text.length(), start + CLAIM_MAX_CHARS);
        for (int i = markerEnd; i < end; i++) {
            char ch = text.charAt(i);
            if (ch == '。' || ch == '！' || ch == '？' || ch == '!' || ch == '?' || ch == '\n' || ch == '；') {
                end = i;
                break;
            }
        }
        String full = text.substring(start, end).trim();
        String body = text.substring(markerEnd, end).trim().replaceAll("^[，、,:：\\s]+", "");
        return new Claim(full, body.length() < 2 ? "" : body);
    }

    /**
     * 断言里能在证据中找到的最长原话片段长度。
     *
     * @param claim    断言片段
     *
     * @param evidence 证据正文（可空）
     *
     * @return 0 表示找不到任何落脚点
     */
    static int supportOf(String claim, String evidence) {
        if (evidence == null || evidence.isBlank() || claim == null || claim.isEmpty()) {
            return 0;
        }
        String haystack = evidence.replaceAll("\\s+", "");
        String needle = claim.replaceAll("\\s+", "");
        int longest = Math.min(needle.length(), 12);
        for (int size = longest; size >= 2; size--) {
            for (int from = 0; from + size <= needle.length(); from++) {
                String piece = needle.substring(from, from + size);
                if (size == 2 && GENERIC.contains(piece)) {
                    continue;
                }
                if (haystack.contains(piece)) {
                    return size;
                }
            }
        }
        return 0;
    }

    /**
     * 过滤一组回复分段：没有证据的断言整段丢掉。
     *
     * @param segments 分段（可空）
     *
     * @param evidence 可核对的原话（可空）
     *
     * @return 过滤结果（{@code dropped} 是被丢掉的断言行）
     */
    public static Filtered filter(List<String> segments, String evidence) {
        if (segments == null || segments.isEmpty()) {
            return new Filtered(List.of(), List.of());
        }
        List<String> kept = new ArrayList<>(segments.size());
        List<String> dropped = new ArrayList<>(0);
        for (String segment : segments) {
            String claim = firstUnsupportedClaim(segment, evidence);
            if (claim.isEmpty()) {
                kept.add(segment);
            } else {
                dropped.add(claim);
            }
        }
        return new Filtered(kept, dropped);
    }

    /**
     * 把证据拼成一段可匹配的文本（对话 + 记忆）。
     *
     * @param parts 片段（正文；可空）
     *
     * @return 拼接文本（不会为 null）
     */
    public static String evidenceOf(List<String> parts) {
        if (parts == null || parts.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (String value : parts) {
            if (value == null || value.isBlank()) {
                continue;
            }
            text.append(value).append('\n');
        }
        return text.toString();
    }

    /**
     * 过滤结果。
     *
     * @param kept    保留的分段
     *
     * @param dropped 被丢掉的断言（原文，便于告警与回归）
     */
    public record Filtered(List<String> kept, List<String> dropped) {

        /**
         * 是否所有分段都被丢掉了。
         *
         * @return true=一句都不剩
         */
        public boolean empty() {
            return kept.isEmpty();
        }
    }

    /**
     * 一句断言：整句（含标记）与去掉标记后的内容。
     *
     * @param full 整句（告警与回归用）
     *
     * @param body 去掉标记后的内容（拿去比对证据）
     */
    private record Claim(String full, String body) {
    }
}
