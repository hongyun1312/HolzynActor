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

import com.holzyn.actor.domain.debug.service.BuildVersion;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Read-only application release and update information backed by the configured own-site source.
@Service
public class AppReleaseService {

    private static final String CHANNEL_LATEST = "latest";
    private static final String CHANNEL_BETA = "beta";
    private static final String CHANNEL_DEV = "dev";

    private final WebsiteReleaseClient client;
    private final ReleaseProperties properties;

    public AppReleaseService(WebsiteReleaseClient client, ReleaseProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    public Map<String, Object> versionInfo() {
        String version = BuildVersion.version();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", version);
        out.put("displayVersion", displayVersion(version));
        out.put("prerelease", isPrerelease(version));
        out.put("channel", versionChannel(version));
        out.put("updateSourceConfigured", client.configured());
        out.put("releasePageUrl", properties.releasePageUrl());
        return out;
    }

    public Map<String, Object> checkUpdate(String requestedChannel) {
        String currentVersion = BuildVersion.version();
        String channel = resolveChannel(requestedChannel, currentVersion);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configured", client.configured());
        out.put("currentVersion", currentVersion);
        out.put("channel", channel);
        if (!client.configured()) {
            out.put("status", "unconfigured");
            return out;
        }
        if (!isComparable(currentVersion)) {
            throw new IllegalStateException("当前为开发构建（dev），无法比较发布版本");
        }
        WebsiteReleaseClient.ReleaseInfo release = client.latest(channel);
        int comparison = compareVersions(release.version(), currentVersion);
        boolean downgrade = comparison < 0 && !channel.equals(versionChannel(currentVersion));
        out.put("status", comparison > 0 || downgrade ? "available" : "not-available");
        if (downgrade) {
            out.put("downgrade", true);
        }
        out.put("release", release.toMap());
        return out;
    }

    public Map<String, Object> releaseNotes(String requestedChannel) {
        String currentVersion = BuildVersion.version();
        String channel = resolveChannel(requestedChannel, currentVersion);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configured", client.configured());
        out.put("currentVersion", currentVersion);
        out.put("channel", channel);
        if (!client.configured()) {
            out.put("status", "unconfigured");
            return out;
        }
        out.put("status", "ok");
        out.put("release", client.latest(channel).toMap());
        return out;
    }

    static String resolveChannel(String requestedChannel, String currentVersion) {
        if (requestedChannel == null || requestedChannel.isBlank()) {
            String derived = versionChannel(currentVersion);
            return CHANNEL_BETA.equals(derived) ? CHANNEL_BETA : CHANNEL_LATEST;
        }
        String normalized = requestedChannel.trim().toLowerCase(Locale.ROOT);
        if ("latest".equals(normalized) || "stable".equals(normalized)) {
            return CHANNEL_LATEST;
        }
        if (CHANNEL_BETA.equals(normalized)) {
            return CHANNEL_BETA;
        }
        throw new IllegalArgumentException("不支持的更新通道：" + requestedChannel);
    }

    static String versionChannel(String version) {
        if (version == null || version.isBlank()) {
            return CHANNEL_LATEST;
        }
        String value = version.trim();
        if (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1);
        }
        if (CHANNEL_DEV.equalsIgnoreCase(value)) {
            return CHANNEL_DEV;
        }
        int buildStart = value.indexOf('+');
        String withoutBuild = buildStart >= 0 ? value.substring(0, buildStart) : value;
        return withoutBuild.indexOf('-') >= 0 ? CHANNEL_BETA : CHANNEL_LATEST;
    }

    static boolean isPrerelease(String version) {
        return CHANNEL_BETA.equals(versionChannel(version));
    }

    static String displayVersion(String version) {
        if (version == null || version.isBlank()) {
            return "";
        }
        String value = version.trim();
        if (CHANNEL_DEV.equalsIgnoreCase(value)) {
            return CHANNEL_DEV;
        }
        return value.startsWith("v") || value.startsWith("V") ? "v" + value.substring(1) : "v" + value;
    }

    static int compareVersions(String left, String right) {
        SemVer a = parseVersion(left);
        SemVer b = parseVersion(right);
        int core = Integer.compare(a.major(), b.major());
        if (core == 0) {
            core = Integer.compare(a.minor(), b.minor());
        }
        if (core == 0) {
            core = Integer.compare(a.patch(), b.patch());
        }
        if (core != 0) {
            return core;
        }
        if (a.prerelease().isEmpty() && b.prerelease().isEmpty()) {
            return 0;
        }
        if (a.prerelease().isEmpty()) {
            return 1;
        }
        if (b.prerelease().isEmpty()) {
            return -1;
        }
        int count = Math.max(a.prerelease().size(), b.prerelease().size());
        for (int i = 0; i < count; i++) {
            if (i >= a.prerelease().size()) {
                return -1;
            }
            if (i >= b.prerelease().size()) {
                return 1;
            }
            int part = compareIdentifier(a.prerelease().get(i), b.prerelease().get(i));
            if (part != 0) {
                return part;
            }
        }
        return 0;
    }

    private static int compareIdentifier(String left, String right) {
        boolean leftNumeric = isNumeric(left);
        boolean rightNumeric = isNumeric(right);
        if (leftNumeric && rightNumeric) {
            return new BigInteger(left).compareTo(new BigInteger(right));
        }
        if (leftNumeric) {
            return -1;
        }
        if (rightNumeric) {
            return 1;
        }
        return left.compareTo(right);
    }

    private static boolean isNumeric(String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isComparable(String version) {
        try {
            parseVersion(version);
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static SemVer parseVersion(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("version is null");
        }
        String value = raw.trim();
        if (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1);
        }
        int buildStart = value.indexOf('+');
        if (buildStart >= 0) {
            value = value.substring(0, buildStart);
        }
        String[] mainAndPre = value.split("-", 2);
        String[] parts = mainAndPre[0].split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("unsupported version: " + raw);
        }
        int major = parseNumber(parts[0], raw);
        int minor = parseNumber(parts[1], raw);
        int patch = parseNumber(parts[2], raw);
        List<String> prerelease = new ArrayList<>();
        if (mainAndPre.length == 2 && !mainAndPre[1].isEmpty()) {
            for (String identifier : mainAndPre[1].split("\\.")) {
                if (identifier.isEmpty()) {
                    throw new IllegalArgumentException("unsupported version: " + raw);
                }
                prerelease.add(identifier);
            }
        }
        return new SemVer(major, minor, patch, List.copyOf(prerelease));
    }

    private static int parseNumber(String value, String raw) {
        if (!isNumeric(value)) {
            throw new IllegalArgumentException("unsupported version: " + raw);
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("unsupported version: " + raw, e);
        }
    }

    private record SemVer(int major, int minor, int patch, List<String> prerelease) {
    }
}
