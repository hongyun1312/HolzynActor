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

package com.holzyn.actor.app.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Web MVC mapping for the uploaded static resources.
 *
 * Maps /uploads/** URLs to the upload root directory, read from holzyn.actor.upload-dir and
 * defaulting to uploads/ at the repository root, which DataDirResolver redirects consistently. Asset
 * packs such as uploads/scene-assets/<pack>/models/*.glb can then be loaded over HTTP: the frontend
 * development server proxies /uploads to port 18080 through Vite, and the production jar serves them
 * from the same origin.
 *
 * The world sandbox design defines text-to-3D asset directory access through uploads/scene-assets and
 * actor_scene_asset. This mapping makes the asset directory available over HTTP first, so that GLB
 * files are read at runtime and never packed into the jar, which keeps the jar at about 193 MB.
 *
 * Note that uploads/ is listed in .gitignore because runtime assets are not committed. The zip data
 * pack (data/sandbox-xianxia-v1.zip) is committed as the authoritative source and is unpacked into
 * uploads/scene-assets/ by the import script before being served through this mapping.
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    /** Upload root directory from holzyn.actor.upload-dir, which DataDirResolver redirects to uploads/ at the repository root. */
    private final String uploadDir;

    public WebMvcConfig(@Value("${holzyn.actor.upload-dir:./uploads}") String uploadDir) {
        this.uploadDir = uploadDir;
    }

    /**
     * Registers the /uploads/** to file:<upload-dir>/ mapping. The mapping is registered even when the
     * directory is absent, and the framework then answers 404.
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        // Append the trailing separator: with the file: prefix the location must end in / to be
        // treated as a directory.
        String location = "file:" + dir.toString().replace('\\', '/') + "/";
        registry.addResourceHandler("/uploads/**").addResourceLocations(location);
    }
}
