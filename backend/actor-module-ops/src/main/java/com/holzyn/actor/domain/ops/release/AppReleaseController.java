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

package com.holzyn.actor.domain.ops.release;

import com.holzyn.actor.shared.error.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.function.Supplier;

// Same-origin read-only API used by the web settings page and the local desktop shell.
@RestController
@RequestMapping("/api/system")
public class AppReleaseController {

    private final AppReleaseService service;

    public AppReleaseController(AppReleaseService service) {
        this.service = service;
    }

    @GetMapping("/version")
    public R<Map<String, Object>> version() {
        return R.ok(service.versionInfo());
    }

    @GetMapping("/update")
    public R<Map<String, Object>> update(@RequestParam(required = false) String channel) {
        return respond(() -> service.checkUpdate(channel));
    }

    @GetMapping("/update/notes")
    public R<Map<String, Object>> notes(@RequestParam(required = false) String channel) {
        return respond(() -> service.releaseNotes(channel));
    }

    private static R<Map<String, Object>> respond(Supplier<Map<String, Object>> call) {
        try {
            return R.ok(call.get());
        } catch (IllegalArgumentException e) {
            return R.fail(400, e.getMessage());
        } catch (RuntimeException e) {
            return R.fail(502, e.getMessage());
        }
    }
}
