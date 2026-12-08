/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry.ConfigValueSource;
import com.learning.ai.selfhealingdocs.model.ConfigPropertyEntry.SourceKind;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic.DiagnosticSeverity;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * Extracts Spring relaxed-binding {@code @ConfigurationProperties}, {@code @Value} bindings, and
 * {@code application*.properties}/{@code .yml} configuration entries.
 */
@Component
public class ConfigSchemaExtractor {

    private static final Pattern VALUE_PLACEHOLDER_PATTERN =
            Pattern.compile("\\$\\{([^}:]+)(?::([^}]*))?\\}");

    private final RepoScanner repoScanner = new RepoScanner();

    public record ConfigExtractionResult(
            List<ConfigPropertyEntry> properties, List<ExtractionDiagnostic> diagnostics) {}

    private static final class MutableEntry {
        final String module;
        final String canonicalKey;
        String rawKey;
        String type = "String";
        final List<ConfigValueSource> sources = new ArrayList<>();
        final Set<String> consumers = new LinkedHashSet<>();
        LineSpan primarySpan = new LineSpan(1, 1);

        MutableEntry(String module, String canonicalKey, String rawKey) {
            this.module = module;
            this.canonicalKey = canonicalKey;
            this.rawKey = rawKey;
        }
    }

    public ConfigExtractionResult extract(Path repoRoot) {
        Map<String, MutableEntry> entries = new LinkedHashMap<>();
        List<ExtractionDiagnostic> diagnostics = new ArrayList<>();

        RepoScanner.RepoFiles files;
        try {
            files = repoScanner.scan(repoRoot);
        } catch (IOException e) {
            diagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.ERROR,
                            "ConfigSchemaExtractor",
                            repoRoot.toString(),
                            1,
                            "Failed to scan repository: " + e.getMessage()));
            return new ConfigExtractionResult(List.of(), diagnostics);
        }

        for (RepoScanner.SourceFile file : files.javaFiles()) {
            try {
                String content = Files.readString(file.absolutePath(), StandardCharsets.UTF_8);
                extractJavaConfig(
                        file.module(), file.repoRelativePath(), content, entries, diagnostics);
            } catch (IOException e) {
                diagnostics.add(
                        new ExtractionDiagnostic(
                                DiagnosticSeverity.ERROR,
                                "ConfigSchemaExtractor",
                                file.repoRelativePath(),
                                1,
                                "Failed to read Java file: " + e.getMessage()));
            }
        }

        for (RepoScanner.SourceFile file : files.configFiles()) {
            try {
                String content = Files.readString(file.absolutePath(), StandardCharsets.UTF_8);
                extractConfigFile(
                        file.module(), file.repoRelativePath(), content, entries, diagnostics);
            } catch (IOException e) {
                diagnostics.add(
                        new ExtractionDiagnostic(
                                DiagnosticSeverity.ERROR,
                                "ConfigSchemaExtractor",
                                file.repoRelativePath(),
                                1,
                                "Failed to read config file: " + e.getMessage()));
            }
        }

        List<ConfigPropertyEntry> result =
                entries.values().stream()
                        .map(ConfigSchemaExtractor::freezeEntry)
                        .sorted(Comparator.comparing(ConfigPropertyEntry::id))
                        .toList();
        return new ConfigExtractionResult(result, diagnostics);
    }

    public ConfigExtractionResult extractSingleFile(
            String module, String repoRelativePath, String content) {
        Map<String, MutableEntry> entries = new LinkedHashMap<>();
        List<ExtractionDiagnostic> diagnostics = new ArrayList<>();
        if (repoRelativePath.endsWith(".java")) {
            extractJavaConfig(module, repoRelativePath, content, entries, diagnostics);
        } else {
            extractConfigFile(module, repoRelativePath, content, entries, diagnostics);
        }
        List<ConfigPropertyEntry> result =
                entries.values().stream()
                        .map(ConfigSchemaExtractor::freezeEntry)
                        .sorted(Comparator.comparing(ConfigPropertyEntry::id))
                        .toList();
        return new ConfigExtractionResult(result, diagnostics);
    }

    private void extractJavaConfig(
            String module,
            String filePath,
            String sourceCode,
            Map<String, MutableEntry> entries,
            List<ExtractionDiagnostic> diagnostics) {
        ParserConfiguration config =
                new ParserConfiguration()
                        .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25);
        ParseResult<CompilationUnit> parseResult = new JavaParser(config).parse(sourceCode);
        if (parseResult.getResult().isEmpty()) {
            diagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "ConfigSchemaExtractor",
                            filePath,
                            1,
                            "Unable to parse Java file for config extraction"));
            return;
        }

        CompilationUnit cu = parseResult.getResult().get();
        String pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");

        for (TypeDeclaration<?> type : cu.getTypes()) {
            String fqcn =
                    pkg.isEmpty() ? type.getNameAsString() : pkg + "." + type.getNameAsString();
            Optional<String> prefix = extractConfigPropertiesPrefix(type);
            if (prefix.isPresent()) {
                extractConfigurationPropertiesType(
                        module, filePath, fqcn, prefix.get(), type, entries);
            }
            extractValueAnnotations(module, filePath, fqcn, type, entries);
        }
    }

    private void extractConfigurationPropertiesType(
            String module,
            String filePath,
            String consumerFqcn,
            String prefix,
            TypeDeclaration<?> type,
            Map<String, MutableEntry> entries) {
        Map<String, TypeDeclaration<?>> nestedTypes = new LinkedHashMap<>();
        for (var member : type.getMembers()) {
            if (member instanceof TypeDeclaration<?> nested) {
                nestedTypes.put(nested.getNameAsString(), nested);
            }
        }

        if (type instanceof RecordDeclaration record) {
            for (Parameter param : record.getParameters()) {
                String key = joinPrefix(prefix, toKebabCase(param.getNameAsString()));
                LineSpan span =
                        param.getRange()
                                .map(r -> new LineSpan(r.begin.line, r.end.line))
                                .orElse(new LineSpan(1, 1));
                String paramType = param.getType().asString();
                if (nestedTypes.containsKey(paramType)) {
                    extractConfigurationPropertiesType(
                            module,
                            filePath,
                            consumerFqcn + "." + paramType,
                            key,
                            nestedTypes.get(paramType),
                            entries);
                } else {
                    recordSource(
                            entries,
                            module,
                            key,
                            paramType,
                            consumerFqcn,
                            new ConfigValueSource(
                                    SourceKind.CODE_INITIALIZER, filePath, null, 1, span));
                }
            }
        } else if (type instanceof ClassOrInterfaceDeclaration cid) {
            for (FieldDeclaration field : cid.getFields()) {
                if (field.isStatic()) {
                    continue;
                }
                for (VariableDeclarator varDecl : field.getVariables()) {
                    String fieldType = varDecl.getType().asString();
                    String key = joinPrefix(prefix, toKebabCase(varDecl.getNameAsString()));
                    LineSpan span =
                            field.getRange()
                                    .map(r -> new LineSpan(r.begin.line, r.end.line))
                                    .orElse(new LineSpan(1, 1));
                    if (nestedTypes.containsKey(fieldType)) {
                        extractConfigurationPropertiesType(
                                module,
                                filePath,
                                consumerFqcn + "." + fieldType,
                                key,
                                nestedTypes.get(fieldType),
                                entries);
                    } else {
                        String init =
                                varDecl.getInitializer()
                                        .map(Object::toString)
                                        .map(ConfigSchemaExtractor::cleanCodeLiteral)
                                        .orElse(null);
                        recordSource(
                                entries,
                                module,
                                key,
                                fieldType,
                                consumerFqcn,
                                new ConfigValueSource(
                                        SourceKind.CODE_INITIALIZER, filePath, init, 1, span));
                    }
                }
            }
        }
    }

    private void extractValueAnnotations(
            String module,
            String filePath,
            String consumerFqcn,
            TypeDeclaration<?> type,
            Map<String, MutableEntry> entries) {
        if (type instanceof ClassOrInterfaceDeclaration cid) {
            for (FieldDeclaration field : cid.getFields()) {
                for (AnnotationExpr ann : field.getAnnotations()) {
                    if (isValueAnnotation(ann)) {
                        LineSpan span =
                                ann.getRange()
                                        .map(r -> new LineSpan(r.begin.line, r.end.line))
                                        .orElse(new LineSpan(1, 1));
                        String fieldType = field.getCommonType().asString();
                        parseValueAnnotation(
                                module, filePath, consumerFqcn, fieldType, ann, span, entries);
                    }
                }
            }
            for (ConstructorDeclaration ctor : cid.getConstructors()) {
                for (Parameter param : ctor.getParameters()) {
                    for (AnnotationExpr ann : param.getAnnotations()) {
                        if (isValueAnnotation(ann)) {
                            LineSpan span =
                                    ann.getRange()
                                            .map(r -> new LineSpan(r.begin.line, r.end.line))
                                            .orElse(new LineSpan(1, 1));
                            parseValueAnnotation(
                                    module,
                                    filePath,
                                    consumerFqcn,
                                    param.getType().asString(),
                                    ann,
                                    span,
                                    entries);
                        }
                    }
                }
            }
        }
    }

    private void parseValueAnnotation(
            String module,
            String filePath,
            String consumerFqcn,
            String typeName,
            AnnotationExpr ann,
            LineSpan span,
            Map<String, MutableEntry> entries) {
        extractAnnotationString(ann)
                .ifPresent(expr -> {
                    Matcher matcher = VALUE_PLACEHOLDER_PATTERN.matcher(expr);
                    while (matcher.find()) {
                        String rawKey = matcher.group(1).trim();
                        String defaultVal = matcher.group(2);
                        recordSource(
                                entries,
                                module,
                                rawKey,
                                typeName,
                                consumerFqcn,
                                new ConfigValueSource(
                                        SourceKind.VALUE_ANNOTATION,
                                        filePath,
                                        defaultVal,
                                        1,
                                        span));
                    }
                });
    }

    private void extractConfigFile(
            String module,
            String filePath,
            String content,
            Map<String, MutableEntry> entries,
            List<ExtractionDiagnostic> diagnostics) {
        if (filePath.endsWith(".properties")) {
            extractPropertiesFile(module, filePath, content, entries);
        } else {
            extractYamlFile(module, filePath, content, entries, diagnostics);
        }
    }

    private void extractPropertiesFile(
            String module, String filePath, String content, Map<String, MutableEntry> entries) {
        String[] lines = content.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }
            int sep = findPropertySeparator(trimmed);
            if (sep <= 0) {
                continue;
            }
            String key = trimmed.substring(0, sep).trim();
            String value = trimmed.substring(sep + 1).trim();
            LineSpan span = new LineSpan(i + 1, i + 1);
            recordApplicationValue(
                    entries, module, key, SourceKind.APPLICATION_PROPERTIES, filePath, value, span);
        }
    }

    private void extractYamlFile(
            String module,
            String filePath,
            String content,
            Map<String, MutableEntry> entries,
            List<ExtractionDiagnostic> diagnostics) {
        try {
            Yaml yaml = new Yaml();
            for (Node root : yaml.composeAll(new StringReader(content))) {
                if (root != null) {
                    walkYamlNode(module, filePath, "", root, entries);
                }
            }
        } catch (RuntimeException e) {
            diagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "ConfigSchemaExtractor",
                            filePath,
                            1,
                            "YAML parse diagnostic: " + e.getMessage()));
        }
    }

    private void walkYamlNode(
            String module,
            String filePath,
            String prefix,
            Node node,
            Map<String, MutableEntry> entries) {
        if (node instanceof MappingNode mapping) {
            for (NodeTuple tuple : mapping.getValue()) {
                if (!(tuple.getKeyNode() instanceof ScalarNode keyScalar)) {
                    continue;
                }
                String nextPrefix = joinPrefix(prefix, keyScalar.getValue());
                walkYamlNode(module, filePath, nextPrefix, tuple.getValueNode(), entries);
            }
        } else if (node instanceof SequenceNode seq && !prefix.isEmpty()) {
            List<Node> items = seq.getValue();
            for (int i = 0; i < items.size(); i++) {
                walkYamlNode(module, filePath, prefix + "[" + i + "]", items.get(i), entries);
            }
        } else if (node instanceof ScalarNode scalar && !prefix.isEmpty()) {
            int startLine = scalar.getStartMark() != null ? scalar.getStartMark().getLine() + 1 : 1;
            int endLine =
                    scalar.getEndMark() != null ? scalar.getEndMark().getLine() + 1 : startLine;
            recordApplicationValue(
                    entries,
                    module,
                    prefix,
                    SourceKind.APPLICATION_YAML,
                    filePath,
                    scalar.getValue(),
                    new LineSpan(startLine, endLine));
        }
    }

    private void recordApplicationValue(
            Map<String, MutableEntry> entries,
            String module,
            String rawKey,
            SourceKind sourceKind,
            String filePath,
            String rawValue,
            LineSpan span) {
        recordSource(
                entries,
                module,
                rawKey,
                null,
                null,
                new ConfigValueSource(sourceKind, filePath, rawValue, 2, span));

        if (rawValue != null) {
            Matcher matcher = VALUE_PLACEHOLDER_PATTERN.matcher(rawValue);
            if (matcher.find()) {
                String placeholderDefault = substitutePlaceholderDefaults(rawValue, matcher);
                recordSource(
                        entries,
                        module,
                        rawKey,
                        null,
                        null,
                        new ConfigValueSource(
                                SourceKind.ENV_PLACEHOLDER, filePath, placeholderDefault, 3, span));
            }
        }
    }

    private static String substitutePlaceholderDefaults(String rawValue, Matcher matcher) {
        matcher.reset();
        StringBuilder resolved = new StringBuilder();
        boolean anyDefault = false;
        while (matcher.find()) {
            String defaultVal = matcher.group(2);
            if (defaultVal != null) {
                anyDefault = true;
                matcher.appendReplacement(resolved, Matcher.quoteReplacement(defaultVal));
            } else {
                matcher.appendReplacement(resolved, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(resolved);
        return anyDefault ? resolved.toString() : null;
    }

    private void recordSource(
            Map<String, MutableEntry> entries,
            String module,
            String rawKey,
            String type,
            String consumer,
            ConfigValueSource source) {
        String canonicalKey = StableIdFactory.canonicalizeConfigKey(rawKey);
        if (canonicalKey.isEmpty()) {
            return;
        }
        String mapKey = module + "::" + canonicalKey;
        MutableEntry entry =
                entries.computeIfAbsent(
                        mapKey, ignored -> new MutableEntry(module, canonicalKey, rawKey));
        if (type != null && !type.isBlank() && "String".equals(entry.type)) {
            entry.type = type;
        }
        if (consumer != null && !consumer.isBlank()) {
            entry.consumers.add(consumer);
        }
        if (source.kind() == SourceKind.CODE_INITIALIZER
                || source.kind() == SourceKind.VALUE_ANNOTATION) {
            entry.primarySpan = source.span();
            entry.rawKey = rawKey;
        } else if (entry.sources.isEmpty()) {
            entry.primarySpan = source.span();
        }
        entry.sources.add(source);
    }

    public static Map<String, ConfigPropertyEntry> mergeById(
            Collection<ConfigPropertyEntry> entries) {
        Map<String, MutableEntry> merged = new LinkedHashMap<>();
        for (ConfigPropertyEntry entry : entries) {
            if (entry == null || entry.sources().isEmpty()) {
                continue;
            }
            String mapKey = entry.module() + "::" + entry.canonicalKey();
            MutableEntry target =
                    merged.computeIfAbsent(
                            mapKey,
                            ignored ->
                                    new MutableEntry(
                                            entry.module(), entry.canonicalKey(), entry.rawKey()));
            if (entry.type() != null && !entry.type().isBlank() && "String".equals(target.type)) {
                target.type = entry.type();
            }
            if (entry.consumers() != null) {
                target.consumers.addAll(entry.consumers());
            }
            for (ConfigValueSource source : entry.sources()) {
                if (source.kind() == SourceKind.CODE_INITIALIZER
                        || source.kind() == SourceKind.VALUE_ANNOTATION) {
                    target.primarySpan = source.span();
                    target.rawKey = entry.rawKey();
                } else if (target.sources.isEmpty()) {
                    target.primarySpan = source.span();
                }
                target.sources.add(source);
            }
        }
        Map<String, ConfigPropertyEntry> byId = new LinkedHashMap<>();
        for (MutableEntry entry : merged.values()) {
            ConfigPropertyEntry frozen = freezeEntry(entry);
            byId.put(frozen.id(), frozen);
        }
        return byId;
    }

    /**
     * Resolves defaults in strict precedence order: initializer/inline-default (1) -> application
     * override (2) -> environment-placeholder (3).
     */
    private static ConfigPropertyEntry freezeEntry(MutableEntry entry) {
        List<ConfigValueSource> orderedSources =
                entry.sources.stream()
                        .sorted(
                                Comparator.comparingInt(ConfigValueSource::precedence)
                                        .thenComparing(
                                                ConfigValueSource::filePath,
                                                Comparator.nullsFirst(String::compareTo)))
                        .toList();

        String resolved = null;
        for (ConfigValueSource source : orderedSources) {
            if (source.precedence() == 1 && source.rawValue() != null) {
                resolved = source.rawValue();
            } else if (source.precedence() == 2 && source.rawValue() != null) {
                resolved = source.rawValue();
            } else if (source.precedence() == 3 && source.rawValue() != null) {
                resolved = source.rawValue();
            }
        }

        return new ConfigPropertyEntry(
                StableIdFactory.configKeyId(entry.module, entry.canonicalKey),
                entry.module,
                entry.canonicalKey,
                entry.rawKey,
                entry.type,
                resolved,
                orderedSources,
                List.copyOf(entry.consumers),
                entry.primarySpan);
    }

    private static Optional<String> extractConfigPropertiesPrefix(TypeDeclaration<?> type) {
        for (AnnotationExpr ann : type.getAnnotations()) {
            String simple = simpleName(ann);
            if ("ConfigurationProperties".equals(simple)) {
                return extractAnnotationString(ann);
            }
        }
        return Optional.empty();
    }

    private static Optional<String> extractAnnotationString(AnnotationExpr ann) {
        if (ann instanceof SingleMemberAnnotationExpr single
                && single.getMemberValue() instanceof StringLiteralExpr lit) {
            return Optional.of(lit.asString());
        }
        if (ann instanceof NormalAnnotationExpr normal) {
            for (MemberValuePair pair : normal.getPairs()) {
                String name = pair.getNameAsString();
                if (("value".equals(name) || "prefix".equals(name))
                        && pair.getValue() instanceof StringLiteralExpr lit) {
                    return Optional.of(lit.asString());
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isValueAnnotation(AnnotationExpr ann) {
        return "Value".equals(simpleName(ann));
    }

    private static String simpleName(AnnotationExpr ann) {
        String name = ann.getNameAsString();
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1) : name;
    }

    private static String joinPrefix(String prefix, String key) {
        if (prefix == null || prefix.isBlank()) {
            return key;
        }
        if (key == null || key.isBlank()) {
            return prefix;
        }
        return prefix + "." + key;
    }

    private static String toKebabCase(String input) {
        return input.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
    }

    private static String cleanCodeLiteral(String raw) {
        if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            return raw.substring(1, raw.length() - 1);
        }
        return raw;
    }

    private static int findPropertySeparator(String line) {
        int eq = line.indexOf('=');
        int colon = line.indexOf(':');
        if (eq > 0 && colon > 0) {
            return Math.min(eq, colon);
        }
        return Math.max(eq, colon);
    }
}
