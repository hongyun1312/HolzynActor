package com.holzyn.actor.domain.agent.action.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 行动事件标题的人名去重。
 *
 * <p>事件标题已用「谁：」固定主语，模型生成的行动叙述又常以「谁见/谁听/谁想」起句，
 * 两处都留就成了「阿贵：阿贵见潮水退了」。这里只校验纯函数本身：句首人名去重、
 * 定语用法（「的/家/们」）保留、句中/空值原样返回。</p>
 */
class AgentActionTitleTest {

    @Test
    @DisplayName("句首人名与其后的冒号一并去掉")
    void stripsLeadingNameWithColon() {
        assertThat(AgentActionService.stripLeadingName("阿贵：见潮水退了，把担子放下", "阿贵"))
                .isEqualTo("见潮水退了，把担子放下");
        assertThat(AgentActionService.stripLeadingName("阿贵: 蹲在堤上看水", "阿贵"))
                .isEqualTo("蹲在堤上看水");
        assertThat(AgentActionService.stripLeadingName("阿贵，去打水", "阿贵"))
                .isEqualTo("去打水");
    }

    @Test
    @DisplayName("人名后直接接叙述时不吞正文首字")
    void stripsLeadingNameWithoutSeparator() {
        assertThat(AgentActionService.stripLeadingName("阿贵见潮水退了", "阿贵"))
                .isEqualTo("见潮水退了");
    }

    @Test
    @DisplayName("人名作定语（的/家/们）时保留，避免丢主语")
    void keepsPossessiveUsage() {
        assertThat(AgentActionService.stripLeadingName("阿贵家的院墙被水泡了", "阿贵"))
                .isEqualTo("阿贵家的院墙被水泡了");
        assertThat(AgentActionService.stripLeadingName("阿贵们围在井边", "阿贵"))
                .isEqualTo("阿贵们围在井边");
    }

    @Test
    @DisplayName("句中或名后无正文时原样返回")
    void keepsTextWhenNameNotLeading() {
        assertThat(AgentActionService.stripLeadingName("清晨阿贵见潮水退了", "阿贵"))
                .isEqualTo("清晨阿贵见潮水退了");
        assertThat(AgentActionService.stripLeadingName("把担子放下", "阿贵"))
                .isEqualTo("把担子放下");
        assertThat(AgentActionService.stripLeadingName("阿贵", "阿贵"))
                .isEqualTo("阿贵");
    }

    @Test
    @DisplayName("空值不抛异常也不改写")
    void toleratesNullAndBlank() {
        assertThat(AgentActionService.stripLeadingName(null, "阿贵")).isNull();
        assertThat(AgentActionService.stripLeadingName("阿贵见潮水退了", null))
                .isEqualTo("阿贵见潮水退了");
        assertThat(AgentActionService.stripLeadingName("阿贵见潮水退了", "  "))
                .isEqualTo("阿贵见潮水退了");
        assertThat(AgentActionService.stripLeadingName("", "阿贵")).isEmpty();
    }
}
