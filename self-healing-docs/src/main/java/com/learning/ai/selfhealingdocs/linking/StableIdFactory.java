/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Generates line-number-independent stable identifiers for code artifacts, configuration keys,
 * Markdown sections, and vector-store document hashes.
 */
public final class StableIdFactory {

    private StableIdFactory() {}

    public static String typeId(String module, String fqcn) {
        return "java:type:" + normalizeModule(module) + ":" + fqcn.trim();
    }

    public static String methodId(
            String module, String fqcn, String methodName, List<String> parameterTypes) {
        String params = parameterTypes == null ? "" : String.join(",", parameterTypes);
        return "java:method:"
                + normalizeModule(module)
                + ":"
                + fqcn.trim()
                + "#"
                + methodName.trim()
                + "("
                + params
                + ")";
    }

    public static String endpointId(String module, String httpMethod, String normalizedPath) {
        return endpointId(module, httpMethod, normalizedPath, List.of());
    }

    public static String endpointId(
            String module,
            String httpMethod,
            String normalizedPath,
            List<String> mappingConditions) {
        String method =
                httpMethod == null || httpMethod.isBlank()
                        ? "ANY"
                        : httpMethod.trim().toUpperCase(Locale.ROOT);
        String baseId =
                "api:endpoint:"
                        + normalizeModule(module)
                        + ":"
                        + method
                        + ":"
                        + normalizePath(normalizedPath);
        if (mappingConditions == null || mappingConditions.isEmpty()) {
            return baseId;
        }
        String conditionSuffix =
                mappingConditions.stream()
                        .filter(c -> c != null && !c.isBlank())
                        .map(String::trim)
                        .collect(Collectors.joining(";"));
        return conditionSuffix.isEmpty() ? baseId : baseId + "[" + conditionSuffix + "]";
    }

    public static String cliEntryPointId(String module, String fqcn, String methodName) {
        return "cli:entry:" + normalizeModule(module) + ":" + fqcn.trim() + "#" + methodName.trim();
    }

    public static String configKeyId(String module, String rawKey) {
        return "config:key:" + normalizeModule(module) + ":" + canonicalizeConfigKey(rawKey);
    }

    public static String markdownSectionId(
            String repoRelativePath, List<String> headingSlugs, int collisionOrdinal) {
        String normalizedFile = normalizeFilePath(repoRelativePath);
        String breadcrumb =
                headingSlugs == null || headingSlugs.isEmpty()
                        ? "root"
                        : String.join("/", headingSlugs);
        String suffix = collisionOrdinal > 1 ? "~" + collisionOrdinal : "";
        return "doc:section:" + normalizedFile + "#" + breadcrumb + suffix;
    }

    /**
     * Normalizes configuration property names according to Spring Boot relaxed binding rules
     * (lowercase, keeping dots while removing hyphens and underscores within each segment).
     */
    public static String canonicalizeConfigKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return "";
        }
        String trimmed = rawKey.trim().toLowerCase(Locale.ROOT);
        String[] segments = trimmed.split("\\.");
        StringBuilder builder = new StringBuilder();
        for (String segment : segments) {
            String normalizedSegment = segment.replace("-", "").replace("_", "");
            if (normalizedSegment.isEmpty()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append('.');
            }
            builder.append(normalizedSegment);
        }
        return builder.toString();
    }

    public static String toSlug(String heading) {
        if (heading == null || heading.isBlank()) {
            return "section";
        }
        String normalized =
                Normalizer.normalize(heading, Normalizer.Form.NFKC)
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^\\p{Alnum}\\s-]", "")
                        .trim()
                        .replaceAll("\\s+", "-");
        return normalized.isEmpty() ? "section" : normalized;
    }

    public static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        String cleaned = path.trim().replaceAll("/+", "/");
        if (!cleaned.startsWith("/")) {
            cleaned = "/" + cleaned;
        }
        if (cleaned.length() > 1 && cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned;
    }

    public static String contentHash(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", e);
        }
    }

    private static String normalizeModule(String module) {
        return module == null || module.isBlank() ? "root" : module.trim();
    }

    private static String normalizeFilePath(String path) {
        return path == null ? "" : path.replace('\\', '/').replaceAll("^/+", "");
    }
}
