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

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

// Placeholder adapter for the own-site release API; replace paths and field mapping once finalized.
@Component
public class WebsiteReleaseClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    private final ReleaseProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public WebsiteReleaseClient(ReleaseProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public boolean configured() {
        return properties.isConfigured();
    }

    public ReleaseInfo latest(String channel) {
        String baseUrl = properties.normalizedBaseUrl();
        String query = URLEncoder.encode(channel, StandardCharsets.UTF_8);
        String url = baseUrl + "/api/releases/latest?channel=" + query;
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("release source request interrupted", e);
        } catch (IOException e) {
            throw new IllegalStateException("release source request failed: " + e.getMessage(), e);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("release source returned HTTP " + response.statusCode());
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(response.body());
        } catch (RuntimeException e) {
            throw new IllegalStateException("release source response is invalid JSON: " + e.getMessage(), e);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalStateException("release source response is not a JSON object");
        }
        String version = text(root, "version");
        if (version.isEmpty()) {
            throw new IllegalStateException("release source response has no version");
        }
        String tagName = text(root, "tagName");
        String name = text(root, "name");
        return new ReleaseInfo(
                version,
                tagName.isEmpty() ? "v" + version : tagName,
                name.isEmpty() ? (tagName.isEmpty() ? "v" + version : tagName) : name,
                text(root, "body"),
                text(root, "publishedAt"),
                safeHttpUrl(text(root, "installerUrl")),
                safeHttpUrl(text(root, "releasePageUrl")));
    }

    private static String text(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value == null || value.isNull() ? "" : value.asText("").trim();
    }

    private static String safeHttpUrl(String value) {
        if (value.isEmpty()) {
            return null;
        }
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (uri.getHost() != null && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                return value;
            }
        } catch (IllegalArgumentException ignored) {
            // Invalid links are omitted so callers never hand them to a browser.
        }
        return null;
    }

    public record ReleaseInfo(
            String version,
            String tagName,
            String name,
            String body,
            String publishedAt,
            String installerUrl,
            String releasePageUrl) {

        public Map<String, Object> toMap() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("version", version);
            out.put("tagName", tagName);
            out.put("name", name);
            out.put("body", body);
            out.put("publishedAt", publishedAt);
            out.put("installerUrl", installerUrl);
            out.put("releasePageUrl", releasePageUrl);
            return out;
        }
    }
}
