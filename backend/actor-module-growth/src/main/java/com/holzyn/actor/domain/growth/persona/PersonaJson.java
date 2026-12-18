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

package com.holzyn.actor.domain.growth.persona;

import com.holzyn.actor.domain.growth.persona.PersonaProfile.Dims;
import com.holzyn.actor.domain.growth.persona.PersonaProfile.PersonaSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persona archive JSON codec.
 *
 * <p>Owns the single Jackson dialect for the 11-dimension archive: camelCase fields on the Java side,
 * snake_case keys in JSON, matching {@code growth/persona_schema_v2.json} and the baseline fixtures.</p>
 *
 * <p>Why not the global mapper: the global one serves other domains with camelCase, while the archive
 * contract requires snake_case (same as the existing {@code possible_states} / {@code hard_gate_json}
 * columns). A private dialect keeps "change the global strategy" from rewriting every JSON column.</p>
 *
 * <p>Jackson 3 ({@code tools.jackson}) throughout, matching the rest of the codebase; annotations still
 * come from {@code com.fasterxml.jackson.annotation}. Unknown properties are ignored by default, so
 * older archives stay readable.</p>
 *
 * <p>Numbers are read from text on purpose: models write {@code "land":"三亩"} where the contract says
 * a number, and a strict reader throws away the whole archive over one such value. See
 * {@link #NUMBER_MODULE}.</p>
 */
public final class PersonaJson {

    private static final Logger log = LoggerFactory.getLogger(PersonaJson.class);

    /**
     * Reads a number from whatever the model wrote, null when it cannot.
     *
     * <p>One text-valued number used to cost the containing dimension, and a dimension such as
     * {@code identity} carries property, class and livelihood — the parts that make a resident
     * concrete. Reading "三亩" as no value at all is a far smaller loss than dropping the dimension.</p>
     */
    private static final SimpleModule NUMBER_MODULE = new SimpleModule("persona-flexible-numbers")
            .addDeserializer(Double.class, new FlexibleNumber<>(value -> value))
            .addDeserializer(Integer.class, new FlexibleNumber<>(value -> (int) Math.round(value)))
            .addDeserializer(Long.class, new FlexibleNumber<>(value -> (long) Math.round(value)));

    /** Archive mapper (snake_case naming; null suppression is carried by the annotated models). */
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .addModule(NUMBER_MODULE)
            .build();

    /**
     * Reader used only by the recovery path: model-written archives sometimes carry a literal newline
     * inside a long text value, which strict JSON rejects.
     */
    private static final ObjectMapper LENIENT = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .addModule(NUMBER_MODULE)
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
            .enable(JsonReadFeature.ALLOW_BACKSLASH_ESCAPING_ANY_CHARACTER)
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();

    private PersonaJson() {
    }

    /**
     * Number reader that tolerates text and picks out the digits it finds.
     *
     * @param <T> target number type
     */
    private static final class FlexibleNumber<T extends Number> extends ValueDeserializer<T> {

        private final java.util.function.DoubleFunction<T> factory;

        private FlexibleNumber(java.util.function.DoubleFunction<T> factory) {
            this.factory = factory;
        }

        @Override
        public T deserialize(JsonParser p, DeserializationContext ctxt) {
            JsonToken token = p.currentToken();
            if (token == JsonToken.VALUE_NUMBER_INT || token == JsonToken.VALUE_NUMBER_FLOAT) {
                return factory.apply(p.getDoubleValue());
            }
            if (token == JsonToken.VALUE_NULL) {
                return null;
            }
            String raw = p.getValueAsString(null);
            if (raw == null) {
                p.skipChildren();
                return null;
            }
            // Keep digits, sign and decimal point: "约 40 贯" reads as 40, "三亩" reads as nothing.
            String digits = raw.replaceAll("[^0-9.\\-]", "");
            if (digits.isEmpty() || digits.equals("-") || digits.equals(".")) {
                return null;
            }
            try {
                return factory.apply(Double.parseDouble(digits));
            } catch (NumberFormatException e) {
                // Several numbers in one value ("3-4 亩") have no single reading, so no value is the
                // honest answer; the schema allows the field to stay null.
                return null;
            }
        }
    }

    /**
     * Archive mapper for read-only use; do not reconfigure it.
     *
     * @return the archive mapper
     */
    public static ObjectMapper mapper() {
        return MAPPER;
    }

    /**
     * Deserialises an archive.
     *
     * @param json JSON text, may be null
     *
     * @return the archive; null when the text is empty
     *
     * @throws IllegalArgumentException when the JSON is not usable (callers degrade, never propagate)
     */
    public static PersonaProfile read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, PersonaProfile.class);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("档案 JSON 解析失败：" + e.getOriginalMessage(), e);
        }
    }

    /**
     * Serialises an archive (persistence, audit and few-shot output).
     *
     * @param profile archive, may be null
     *
     * @return JSON text; null when the archive is null
     */
    public static String write(PersonaProfile profile) {
        if (profile == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(profile);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("档案 JSON 序列化失败：" + e.getOriginalMessage(), e);
        }
    }

    /**
     * Lenient read: null instead of an exception (historical archives must never block world runtime).
     *
     * <p>A single unusable field used to discard the whole archive, which is why archives of about
     * 1.4 KB replaced full ones after a model wrote one value in the wrong shape. The recovery path
     * below binds dimension by dimension, so one bad value costs one dimension instead of all eleven.</p>
     *
     * @param json JSON text
     *
     * @return the archive, or null when nothing usable is left
     */
    public static PersonaProfile readQuietly(String json) {
        try {
            return read(json);
        } catch (RuntimeException strictFailure) {
            return readByDimension(json, strictFailure);
        }
    }

    /**
     * Rebuilds an archive from the parts that still bind, after strict binding refused the document.
     *
     * @param json JSON text
     *
     * @param strictFailure the error that sent us here (logged, so the next round can see the cause)
     *
     * @return the archive; null when not one dimension could be bound
     */
    private static PersonaProfile readByDimension(String json, RuntimeException strictFailure) {
        JsonNode root;
        try {
            root = asObject(LENIENT.readTree(json));
        } catch (RuntimeException unreadable) {
            log.warn("[档案解析] 严格与宽松解析均失败，档案按缺失处理：{} 原文={}",
                    unreadable.getMessage(), excerpt(json));
            return null;
        }
        if (root == null) {
            return null;
        }
        PersonaProfile profile = new PersonaProfile();
        profile.setSchemaVersion(intOrNull(root, "schema_version", PersonaSchema.SCHEMA_VERSION));
        profile.setProfileId(longOrNull(root, "profile_id"));
        profile.setProjectId(longOrNull(root, "project_id"));
        profile.setPersonaVersion(intOrNull(root, "persona_version", 1));
        profile.setGeneratedBy(textOrNull(root, "generated_by"));
        profile.setGeneratedScene(textOrNull(root, "generated_scene"));
        profile.setGeneratedGameSecond(longOrNull(root, "generated_game_second"));
        profile.setSources(PersonaSchema.defaultSources());
        profile.setDims(new Dims());
        List<String> failed = new ArrayList<>();
        bindDims(profile.getDims(), asObject(root.path("dims")), failed);
        bindSources(profile, root);
        if (isEmpty(profile.getDims())) {
            return null;
        }
        log.warn("[档案解析] 严格解析失败，已按维降级重建：失维={} 原因={}",
                failed.isEmpty() ? "无（仅容器形态异常）" : failed, strictFailure.getMessage());
        return profile;
    }

    /**
     * Binds the eleven dimensions one at a time; a dimension that fails is dropped, not the archive.
     *
     * @param dims target container
     *
     * @param node the {@code dims} object, already unwrapped
     *
     * @param failed collects the keys that could not be bound
     */
    private static void bindDims(Dims dims, JsonNode node, List<String> failed) {
        if (node == null) {
            return;
        }
        dims.setIdentity(bind(node, PersonaSchema.Dims.IDENTITY, PersonaDims.Identity.class, failed));
        dims.setAppearance(bind(node, PersonaSchema.Dims.APPEARANCE, PersonaDims.Appearance.class, failed));
        dims.setPhysio(bind(node, PersonaSchema.Dims.PHYSIO, PersonaDims.Physio.class, failed));
        dims.setPersonality(bind(node, PersonaSchema.Dims.PERSONALITY, PersonaDims.Personality.class, failed));
        dims.setValues(bind(node, PersonaSchema.Dims.VALUES, PersonaDims.Values.class, failed));
        dims.setAbility(bind(node, PersonaSchema.Dims.ABILITY, PersonaDims.Ability.class, failed));
        dims.setVoice(bind(node, PersonaSchema.Dims.VOICE, PersonaDims.Voice.class, failed));
        dims.setHabits(bind(node, PersonaSchema.Dims.HABITS, PersonaDims.Habits.class, failed));
        dims.setExperience(bind(node, PersonaSchema.Dims.EXPERIENCE, PersonaDims.Experience.class, failed));
        dims.setDevelopment(bind(node, PersonaSchema.Dims.DEVELOPMENT, PersonaDims.Development.class, failed));
        dims.setMask(bind(node, PersonaSchema.Dims.MASK, PersonaDims.Mask.class, failed));
    }

    /**
     * Binds the per-dimension source declaration, skipping entries that do not bind.
     *
     * @param profile target archive (already carrying the default declaration)
     *
     * @param root document root
     */
    private static void bindSources(PersonaProfile profile, JsonNode root) {
        JsonNode node = asObject(root.path("_sources"));
        if (node == null || node.isEmpty()) {
            return;
        }
        Map<String, PersonaSource> sources = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : node.properties()) {
            try {
                PersonaSource source = MAPPER.treeToValue(entry.getValue(), PersonaSource.class);
                if (source != null) {
                    sources.put(entry.getKey(), source);
                }
            } catch (RuntimeException ignored) {
                // A malformed declaration only loses that one key; the default covers the rest.
            }
        }
        if (!sources.isEmpty()) {
            profile.setSources(sources);
        }
    }

    /**
     * Binds one field of the container.
     *
     * @param parent containing object
     *
     * @param key JSON key
     *
     * @param type target type
     *
     * @param failed collects the key when binding throws
     *
     * @param <T> target type
     *
     * @return the bound value, or null when absent or unbindable
     */
    private static <T> T bind(JsonNode parent, String key, Class<T> type, List<String> failed) {
        JsonNode node = asObject(parent.path(key));
        if (node == null || node.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.treeToValue(node, type);
        } catch (RuntimeException e) {
            failed.add(key);
            return null;
        }
    }

    /**
     * Accepts an object, or folds the objects of an array into one.
     *
     * <p>A model that wraps the archive (or its {@code dims}) in a one-element array is still
     * describing one archive; an array of partial objects is folded so no part is lost.</p>
     *
     * @param node raw node
     *
     * @return an object node, or null when there is nothing to read
     */
    private static JsonNode asObject(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            return node;
        }
        if (!node.isArray()) {
            return null;
        }
        var merged = MAPPER.createObjectNode();
        boolean any = false;
        for (JsonNode element : node) {
            if (element == null || !element.isObject()) {
                continue;
            }
            any = true;
            element.properties().forEach(e -> merged.set(e.getKey(), e.getValue()));
        }
        return any ? merged : null;
    }

    private static boolean isEmpty(Dims dims) {
        for (String dim : PersonaSchema.ALL_DIMS) {
            if (dims.byKey(dim) != null) {
                return false;
            }
        }
        return true;
    }

    private static Integer intOrNull(JsonNode root, String key, Integer fallback) {
        JsonNode node = root.path(key);
        if (node.isNumber()) {
            return node.asInt();
        }
        return node.isTextual() && node.asText().matches("-?\\d+") ? node.asInt() : fallback;
    }

    private static Long longOrNull(JsonNode root, String key) {
        JsonNode node = root.path(key);
        if (node.isNumber()) {
            return node.asLong();
        }
        return node.isTextual() && node.asText().matches("-?\\d+") ? node.asLong() : null;
    }

    private static String textOrNull(JsonNode root, String key) {
        JsonNode node = root.path(key);
        return node.isTextual() && !node.asText().isBlank() ? node.asText() : null;
    }

    private static String excerpt(String json) {
        if (json == null) {
            return "null";
        }
        String flat = json.replace('\n', ' ').replace('\r', ' ');
        return flat.length() <= 200 ? flat : flat.substring(0, 200);
    }
}
