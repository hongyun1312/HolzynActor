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

package com.holzyn.actor.domain.character.api;

import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.domain.character.dto.CharacterDTO;
import com.holzyn.actor.domain.character.dto.RelationBatchDTO;
import com.holzyn.actor.domain.character.dto.RelationGenerateDTO;
import com.holzyn.actor.domain.character.dto.RelationWriteDTO;
import com.holzyn.actor.domain.character.vo.CharacterCardVO;
import com.holzyn.actor.domain.character.vo.CharacterRelationGraphVO;
import com.holzyn.actor.domain.character.vo.CharacterRelationVO;
import com.holzyn.actor.domain.character.vo.CharacterVO;
import com.holzyn.actor.domain.character.vo.RelationDraftVO;
import com.holzyn.actor.domain.character.service.CharacterCardService;
import com.holzyn.actor.domain.character.service.CharacterRelationService;
import com.holzyn.actor.domain.character.service.CharacterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 角色库与角色卡控制器（A- / A-）。
 * <p>职责：提供角色 CRUD、角色卡生成/最新版本/版本历史/手动编辑、角色关系拓扑图/
 * 关系 AI 生成预览/批量入库等接口。统一返回 R&lt;T&gt;，角色归属经 角色→项目→用户 两级校验。</p>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CharacterController {

    private final CharacterService characterService;
    private final CharacterCardService characterCardService;
    private final CharacterRelationService characterRelationService;

    /**
     * 项目角色列表。
     *
     * @param projectId 项目 ID
     *
     * @return 角色列表（含是否已生成角色卡标记）
     */
    @GetMapping("/worlds/{projectId}/characters")
    public R<List<CharacterVO>> list(@PathVariable("projectId") Long projectId) {
        return R.ok(characterService.list(projectId));
    }

    /**
     * 一键为项目全部角色生成角色卡（AI，逐角色串行；幂等：已覆盖的复用既有档案）。
     *
     * <p><b> 入边批次</b>：本端点原在 {@code ProjectController}，是 {@code project -> npc} 入边里
     * 唯一「纯转发」的一处。角色卡是 npc 域的写操作（{@code actor_profile.persona_json}），
     * 世界侧控制器只该管世界观设定——把端点搬回数据所有者的控制器，路由（
     * {@code POST /api/worlds/{id}/generate-cards}）与响应形状都不变，却少了一次跨模块编译期依赖。</p>
     *
     * @param projectId 项目主键
     *
     * @return 每个角色的生成结果列表
     */
    @PostMapping("/worlds/{projectId}/generate-cards")
    public R<List<Map<String, Object>>> generateCards(@PathVariable("projectId") Long projectId) {
        return R.ok(characterCardService.generateAllCards(projectId));
    }

    /**
     * 项目「角色关系拓扑图」数据（角色页「关系拓扑」Tab + 全局拓扑页数据源）。
     * <p>返回全角色网络图所需结构：nodes=NPC + 普通人群成员 + 幽灵角色三类节点，
     * relations=项目下全部关系（端点已解析为节点 key，自环过滤）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 拓扑图 VO（nodes + relations）
     */
    @GetMapping("/worlds/{projectId}/character-relations")
    public R<CharacterRelationGraphVO> relationsGraph(@PathVariable("projectId") Long projectId) {
        return R.ok(characterService.relationsGraph(projectId));
    }

    /**
     * AI 生成角色关系预览（不落库； 支持普通型 NPC 范围）。
     * <p>scope=character 生成「当前选中特殊 NPC」的关系；scope=crowd 生成「当前选中普通型 NPC」的关系；
     * scope=project 生成全项目角色关系网络。
     * AI 读取项目世界观 + 现有角色/普通人群名单（+单角色详细信息），返回识别并清洗后的关系草稿，
     * 供前端预览确认后再调用批量入库接口写入。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 关系草稿列表（RelationDraftVO）
     */
    @PostMapping("/worlds/{projectId}/character-relations/generate")
    public R<List<RelationDraftVO>> generateRelations(@PathVariable("projectId") Long projectId,
                                                      @RequestBody(required = false) RelationGenerateDTO dto) {
        return R.ok(characterRelationService.generate(projectId, dto == null ? new RelationGenerateDTO("character", null, null, "supplement") : dto));
    }

    /**
     * 关系批量入库（预览确认后写入）。
     * <p>mode=rebuild 先清空相关范围（crowdId 非空=该普通 NPC 相关关系；characterId 非空=该特殊角色相关关系；
     * 否则整个项目关系表）再写入；
     * 写入时端点命中已存在 NPC 存 id+名，否则名称兜底（id=0 + from_name/to_name）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return {added 实际写入条数, total 提交条数}
     */
    @PostMapping("/worlds/{projectId}/character-relations/batch")
    public R<Map<String, Object>> batchSaveRelations(@PathVariable("projectId") Long projectId,
                                                     @RequestBody(required = false) RelationBatchDTO dto) {
        return R.ok(characterRelationService.batchSave(projectId,
                dto == null ? new RelationBatchDTO("supplement", null, null, List.of()) : dto));
    }

    /**
     * 手动新增角色关系（，用户：角色关系手动 CRUD）。
     * <p>端点支持 characterRef（special:{id}/crowd:{id}，修 幽灵歧义）与名称兜底；
     * 可带好感/信任/状态初始值（缺省 0/0/按状态机计算）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 新增后的关系行 VO
     */
    @PostMapping("/worlds/{projectId}/character-relations")
    public R<CharacterRelationVO> createRelation(@PathVariable("projectId") Long projectId,
                                                 @RequestBody(required = false) RelationWriteDTO dto) {
        return R.ok(characterRelationService.create(projectId, dto));
    }

    /**
     * 手动编辑角色关系（，用户）：端点/类型/描述/好感/信任/状态可改（空字段保留原值）。
     *
     * @param id 关系主键
     *
     * @param dto 写入入参（可空字段=保留原值）
     *
     * @return 更新后的关系行 VO
     */
    @PutMapping("/character-relations/{id}")
    public R<CharacterRelationVO> updateRelation(@PathVariable("id") Long id,
                                                 @RequestBody(required = false) RelationWriteDTO dto) {
        return R.ok(characterRelationService.update(id, dto));
    }

    /**
     * 手动删除角色关系（，用户）。
     *
     * @param id 关系主键
     *
     * @return 删除确认
     */
    @DeleteMapping("/character-relations/{id}")
    public R<Map<String, Object>> deleteRelation(@PathVariable("id") Long id) {
        characterRelationService.delete(id);
        return R.ok(Map.of("id", id, "deleted", true));
    }

    /**
     * 角色关系 AI 精修。
     * <p>把「当前状态+数值+双方档案+世界观」交 AI 综合判断好感/信任/状态，解析钳制后落库；
     * scene=relation_refine 用量，模板 code=relation_refine 可在「设置→Prompt」编辑。</p>
     *
     * @param projectId 项目 ID
     *
     * @param id 关系主键
     *
     * @return 精修后的关系行 VO
     */
    @PostMapping("/worlds/{projectId}/character-relations/{id}/ai-refine")
    public R<CharacterRelationVO> aiRefineRelation(@PathVariable("projectId") Long projectId,
                                                   @PathVariable("id") Long id) {
        return R.ok(characterRelationService.aiRefine(projectId, id));
    }

    /**
     * 角色。
     *
     * @param projectId 项目 ID
     *
     * @param dto 角色入参
     *
     * @return 创建后的角色
     */
    @PostMapping("/worlds/{projectId}/characters")
    public R<CharacterVO> create(@PathVariable("projectId") Long projectId, @Valid @RequestBody CharacterDTO dto) {
        return R.ok(characterService.create(projectId, dto));
    }

    /**
     * 角色详情。
     *
     * @param id 角色主键
     *
     * @return 角色详情
     */
    @GetMapping("/characters/{id}")
    public R<CharacterVO> detail(@PathVariable("id") Long id) {
        return R.ok(characterService.detail(id));
    }

    /**
     * 编辑角色。
     *
     * @param id 角色主键
     *
     * @param dto 角色入参
     *
     * @return 更新后的角色
     */
    @PutMapping("/characters/{id}")
    public R<CharacterVO> update(@PathVariable("id") Long id, @Valid @RequestBody CharacterDTO dto) {
        return R.ok(characterService.update(id, dto));
    }

    /**
     * 删除角色（软删除）。
     *
     * @param id 角色主键
     *
     * @return 删除确认
     */
    @DeleteMapping("/characters/{id}")
    public R<Map<String, Object>> delete(@PathVariable("id") Long id) {
        characterService.delete(id);
        return R.ok(Map.of("id", id, "deleted", true));
    }

    /**
     * 为单个角色生成（或重新生成）角色卡（AI 结构化输出）。
     *
     * @param id 角色主键
     *
     * @return 新版本角色卡
     */
    @PostMapping("/characters/{id}/generate-card")
    public R<CharacterCardVO> generateCard(@PathVariable("id") Long id) {
        return R.ok(characterCardService.generateCard(id));
    }

    /**
     * 角色卡最新版本。
     *
     * @param id 角色主键
     *
     * @return 最新版本角色卡（无则 data=null）
     */
    @GetMapping("/characters/{id}/card")
    public R<CharacterCardVO> card(@PathVariable("id") Long id) {
        // 归属校验在生成/编辑接口完成；此处直接按角色取最新版本
        characterService.detail(id);
        return R.ok(characterCardService.latestCard(id).orElse(null));
    }

    /**
     * 角色卡版本历史。
     *
     * @param id 角色主键
     *
     * @return 版本列表（升序）
     */
    @GetMapping("/characters/{id}/card/versions")
    public R<List<CharacterCardVO>> cardVersions(@PathVariable("id") Long id) {
        characterService.detail(id);
        return R.ok(characterCardService.versionHistory(id));
    }

    /**
     * 手动编辑角色卡（保存为新版本，source=edited）。
     *
     * @param id 角色主键
     *
     * @param body 编辑入参：{personaJson, systemPrompt}
     *
     * @return 编辑后的角色卡
     */
    @PutMapping("/characters/{id}/card")
    public R<CharacterCardVO> editCard(@PathVariable("id") Long id, @RequestBody Map<String, String> body) {
        return R.ok(characterCardService.editCard(id, body));
    }

    /**
     * AI 补全缺失维。
     *
     * @param id 角色主键
     *
     * @return 补全后的角色档案 VO（无缺失维时直接返回当前档案、零 AI 调用）
     */
    @PostMapping("/characters/{id}/card/complete")
    public R<CharacterCardVO> completeCard(@PathVariable("id") Long id) {
        return R.ok(characterCardService.completeMissingDims(id));
    }

    /**
     * 回滚到指定版本（保存为新版本，source=restored）。
     *
     * @param id 角色主键
     *
     * @param body 入参：{version: 目标版本号}
     *
     * @return 回滚后的角色档案 VO
     */
    @PostMapping("/characters/{id}/card/restore")
    public R<CharacterCardVO> restoreCard(@PathVariable("id") Long id, @RequestBody(required = false) Map<String, Object> body) {
        Integer version = body == null ? null : (body.get("version") instanceof Number n ? n.intValue()
                : (body.get("version") == null ? null : Integer.valueOf(String.valueOf(body.get("version")))));
        return R.ok(characterCardService.restoreVersion(id, version));
    }
}