package com.holzyn.actor.domain.world.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.holzyn.actor.domain.world.api.WorldFrameController;
import com.holzyn.actor.domain.world.service.WorldFrameService;
import com.holzyn.actor.domain.world.vo.WorldFrameVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Contract test for GET /api/worlds/{id}/world-frame (UI V2.0 section 8.4).
 *
 * Why this test has to exist: the endpoint was originally specified to answer 404 when there is no active frame, which
 * made it the only source of 4xx responses in collection rounds, six red DevTools lines per round. The contract now
 * answers 200 unconditionally with an explicit generated field, so the frontend reads that field instead of catching a
 * 404 to decide that no world frame exists yet. This test has to fail if anyone turns that back into a thrown
 * exception or renames the Lombok field, because a changed wire name hides the field from the frontend.
 *
 * Why Spring is not started: the 253 test classes in this repository agree not to load a Spring context, following the
 * WorldConfigYamlTest precedent, so the controller is constructed directly and the Jackson wire field names are pinned
 * here.
 *
 * Module: test/domain/world, interface contract.
 */
class WorldFrameContractTest {

    private final WorldFrameService service = mock(WorldFrameService.class);
    private final WorldFrameController controller = new WorldFrameController(service);
    /** Same source as production: spring.jackson.default-property-inclusion=non_null in application.yml. */
    private final ObjectMapper mapper = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    /** Not generated: the controller must return normally, where no exception means Spring maps it to 200, not to 404. */
    @Test
    @DisplayName("无 active 帧：GET /world-frame 返回 200 载荷（generated=false + hint），不再抛 404")
    void current_noFrame_returnsPendingNotThrows() {
        WorldFrameVO pending = new WorldFrameVO();
        pending.setGenerated(false);
        pending.setProjectId(1L);
        pending.setHint(WorldFrameService.HINT_NO_FRAME);
        when(service.getActiveFrame(1L)).thenReturn(pending);

        WorldFrameVO vo = assertDoesNotThrow(() -> controller.current(1L),
                "未生成世界帧是正常状态，控制器不得抛异常（抛异常会被映射为 4xx）");
        assertEquals(Boolean.FALSE, vo.getGenerated());
        assertEquals(1L, vo.getProjectId(), "未生成时也要能归位到项目（前端单页多项目复用）");
        assertEquals(WorldFrameService.HINT_NO_FRAME, vo.getHint(), "必须给出人类可读原因，前端直接展示");
        assertNull(vo.getFrameId(), "未生成时不得伪造帧字段");
    }

    /** The wire field names are the only contract between front and back end, and the frontend reads res.generated and res.hint. */
    @Test
    @DisplayName("JSON 线格式：generated / hint 字段名固定（前端据 generated 走未生成分支）")
    void wireFormat_pinsGeneratedAndHint() throws Exception {
        WorldFrameVO pending = new WorldFrameVO();
        pending.setGenerated(false);
        pending.setProjectId(7L);
        pending.setHint(WorldFrameService.HINT_NO_FRAME);
        String pendingJson = mapper.writeValueAsString(pending);
        assertTrue(pendingJson.contains("\"generated\":false"),
                "未生成必须序列化为 generated:false（实际：" + pendingJson + "）");
        assertTrue(pendingJson.contains("\"hint\":"), "hint 必须在线上可达（实际：" + pendingJson + "）");
        assertFalse(pendingJson.contains("frameId"), "未生成不得带出帧数据（null 字段按 non_null 整体省略）");

        WorldFrameVO frame = new WorldFrameVO();
        frame.setFrameId(9L);
        String frameJson = mapper.writeValueAsString(frame);
        assertTrue(frameJson.contains("\"generated\":true"),
                "VO 默认即已生成（既有 toVO 路径不显式设也应为 true，实际：" + frameJson + "）");
        assertFalse(frameJson.contains("\"hint\""), "已生成时 hint 不应出现在线格式里（实际：" + frameJson + "）");
    }
}