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

package com.holzyn.actor.app.common;

import com.holzyn.actor.shared.error.R;

import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only system information controller.
 *
 * Exposes GET /api/system/schema, which reports the database migration status: the highest
 * Flyway version applied and the schema_version recorded in the schema metadata table. The
 * desktop update mechanism and the smoke checks use it to confirm that migrations are in
 * place and that the backend schema matches the entities. Everything here is read-only and
 * no business data is written.
 */
@RestController
@RequestMapping("/api/system")
public class SystemInfoController {

    private static final Logger log = LoggerFactory.getLogger(SystemInfoController.class);

    private final JdbcTemplate jdbcTemplate;
    private final Flyway flyway;

    public SystemInfoController(JdbcTemplate jdbcTemplate, Flyway flyway) {
        this.jdbcTemplate = jdbcTemplate;
        this.flyway = flyway;
    }

    /**
     * Reports the schema migration status as appliedVersion, success, pending, schemaVersion,
     * and meta.
     */
    @GetMapping("/schema")
    public R<Map<String, Object>> schema() {
        Map<String, Object> body = new LinkedHashMap<>();
        try {
            body.put("appliedVersion", flyway.info().current() != null
                    ? flyway.info().current().getVersion() == null
                        ? null : flyway.info().current().getVersion().getVersion()
                    : null);
            body.put("success", flyway.info().current() == null
                    || flyway.info().current().getState().isApplied());
            body.put("pending", flyway.info().pending().length);
        } catch (Exception e) {
            // A legacy, remote, or pre-provisioned database may never have run Flyway, so
            // info() can fail; fall back to the metadata table queries below.
            log.debug("[system] flyway.info 不可用: {}", e.getMessage());
            body.put("appliedVersion", null);
            body.put("success", false);
            body.put("pending", 0);
        }
        try {
            String v = jdbcTemplate.queryForObject(
                    "select meta_value from sys.schema_meta where meta_key = 'schema_version'",
                    String.class);
            body.put("schemaVersion", v);
        } catch (Exception e) {
            // sys.schema_meta is absent in databases older than V2 and in remote MySQL, so the
            // value stays null.
            body.put("schemaVersion", null);
        }
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "select meta_key, meta_value, updated_at from sys.schema_meta order by meta_key");
            body.put("meta", rows);
        } catch (Exception e) {
            body.put("meta", List.of());
        }
        return R.ok(body);
    }
}
