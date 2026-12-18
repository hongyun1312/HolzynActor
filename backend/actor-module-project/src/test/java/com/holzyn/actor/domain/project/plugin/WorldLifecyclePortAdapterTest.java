package com.holzyn.actor.domain.project.plugin;

import com.holzyn.actor.domain.worldstore.WorldIndexDao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Classification snapshot translation of the lifecycle adapter.
 *
 * The registry column keeps the Chinese label while the contract and the API speak in codes, and
 * {@code coalesce} reads null as "leave the column alone" but an empty string as "wipe it". Both
 * rules live here, so they are asserted here rather than through the worldgen confirm.
 */
class WorldLifecyclePortAdapterTest {

    @Test
    @DisplayName("题材编码落索引时变成中文标签，模式原样透传")
    void recordClassificationStoresTheStoredLabel() {
        WorldIndexDao indexDao = mock(WorldIndexDao.class);
        new WorldLifecyclePortAdapter(null, indexDao).recordClassification(7L, "qihuan", "normal");

        verify(indexDao).updateClassification(7L, "奇幻", "normal");
    }

    @Test
    @DisplayName("英文标签与中文标签都归一成落库标签")
    void recordClassificationAcceptsEverySpelling() {
        WorldIndexDao indexDao = mock(WorldIndexDao.class);
        WorldLifecyclePortAdapter adapter = new WorldLifecyclePortAdapter(null, indexDao);

        adapter.recordClassification(7L, "Fantasy", null);
        adapter.recordClassification(7L, "奇幻", null);

        verify(indexDao, times(2)).updateClassification(7L, "奇幻", null);
    }

    @Test
    @DisplayName("null 题材不写空串，避免把索引列清空")
    void recordClassificationKeepsNullGenre() {
        WorldIndexDao indexDao = mock(WorldIndexDao.class);
        new WorldLifecyclePortAdapter(null, indexDao).recordClassification(7L, null, "daily");

        verify(indexDao).updateClassification(7L, null, "daily");
    }
}
