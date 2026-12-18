package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.view.ContentLanguage;
import com.holzyn.actor.shared.view.WorldCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Entity-to-contract mapping of the world setting.
 *
 * The stored genre is the Chinese label, the contract hands out the stable code, and the label in
 * the world's own language is rebuilt by whoever renders the text. These three must not collapse:
 * when the contract carried the label, an English world showed Chinese and an English prompt got
 * Chinese input.
 */
class WorldSettingViewsTest {

    @Test
    @DisplayName("genre：落库中文标签在契约里变成稳定编码，渲染再按世界语言取标签")
    void genreLeavesAsCode() {
        ActorWorldSetting setting = new ActorWorldSetting();
        setting.setProjectId(3L);
        setting.setGenre(WorldCategory.FANTASY.label());
        setting.setContentLanguage(ContentLanguage.EN_US.code());

        WorldSettingView view = WorldSettingViews.of(setting);

        assertEquals("qihuan", view.genre());
        assertEquals("Fantasy", WorldCategory.labelOf(view.genre(), view.language()));
    }

    @Test
    @DisplayName("genre：导入的自由文本不被改写成某个类别，只做首尾空白收敛")
    void freeTextGenrePassesThrough() {
        ActorWorldSetting setting = new ActorWorldSetting();
        setting.setProjectId(3L);
        setting.setGenre(" 科幻末世 ");

        assertEquals("科幻末世", WorldSettingViews.of(setting).genre());
    }

    @Test
    @DisplayName("null 实体映射为 null，不抛异常")
    void nullEntityMapsToNull() {
        assertNull(WorldSettingViews.of(null));
    }
}
