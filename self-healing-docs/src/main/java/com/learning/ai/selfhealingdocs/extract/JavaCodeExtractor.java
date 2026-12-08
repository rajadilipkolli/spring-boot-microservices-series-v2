/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Problem;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.comments.Comment;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.ArrayInitializerExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.nodeTypes.NodeWithJavadoc;
import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.model.CodeArtifact;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic;
import com.learning.ai.selfhealingdocs.model.ExtractionDiagnostic.DiagnosticSeverity;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

/**
 * JavaParser-based extractor targeting Java 25 syntax without compiling or executing target code.
 */
@Component
public class JavaCodeExtractor implements CodeExtractor {

    private static final Map<String, String> MAPPING_HTTP_METHODS =
            Map.of(
                    "GetMapping", "GET",
                    "PostMapping", "POST",
                    "PutMapping", "PUT",
                    "DeleteMapping", "DELETE",
                    "PatchMapping", "PATCH");

    private static final Set<String> SECURITY_ANNOTATIONS =
            Set.of("PreAuthorize", "PostAuthorize", "Secured", "RolesAllowed");

    private static final Set<String> REQUEST_PARAM_ANNOTATIONS =
            Set.of("RequestParam", "PathVariable", "RequestBody", "RequestHeader", "RequestPart");

    private static final List<String> MAPPING_CONDITION_KEYS =
            List.of("params", "headers", "consumes", "produces");

    private final RepoScanner repoScanner = new RepoScanner();

    @Override
    public ExtractionResult extract(Path repoRoot) {
        List<CodeArtifact> allArtifacts = new ArrayList<>();
        List<ExtractionDiagnostic> allDiagnostics = new ArrayList<>();

        RepoScanner.RepoFiles files;
        try {
            files = repoScanner.scan(repoRoot);
        } catch (IOException e) {
            allDiagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.ERROR,
                            "JavaCodeExtractor",
                            repoRoot.toString(),
                            1,
                            "Failed to scan repository: " + e.getMessage()));
            return new ExtractionResult(allArtifacts, allDiagnostics);
        }

        for (RepoScanner.SourceFile file : files.javaFiles()) {
            try {
                String content = Files.readString(file.absolutePath(), StandardCharsets.UTF_8);
                ExtractionResult fileResult =
                        extractFile(file.module(), file.repoRelativePath(), content);
                allArtifacts.addAll(fileResult.artifacts());
                allDiagnostics.addAll(fileResult.diagnostics());
            } catch (IOException e) {
                allDiagnostics.add(
                        new ExtractionDiagnostic(
                                DiagnosticSeverity.ERROR,
                                "JavaCodeExtractor",
                                file.repoRelativePath(),
                                1,
                                "Failed to read Java file: " + e.getMessage()));
            }
        }
        return new ExtractionResult(allArtifacts, allDiagnostics);
    }

    @Override
    public ExtractionResult extractFile(String module, String repoRelativePath, String sourceCode) {
        List<CodeArtifact> artifacts = new ArrayList<>();
        List<ExtractionDiagnostic> diagnostics = new ArrayList<>();

        ParserConfiguration config =
                new ParserConfiguration()
                        .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25);
        JavaParser parser = new JavaParser(config);

        ParseResult<CompilationUnit> parseResult;
        try {
            parseResult = parser.parse(sourceCode);
        } catch (ParseProblemException e) {
            diagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.ERROR,
                            "JavaCodeExtractor",
                            repoRelativePath,
                            1,
                            "Unrecoverable parse error: " + e.getMessage()));
            return new ExtractionResult(artifacts, diagnostics);
        }

        for (Problem problem : parseResult.getProblems()) {
            int line =
                    problem.getLocation()
                            .flatMap(loc -> loc.getBegin().getRange())
                            .map(range -> range.begin.line)
                            .orElse(1);
            diagnostics.add(
                    new ExtractionDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "JavaCodeExtractor",
                            repoRelativePath,
                            line,
                            problem.getVerboseMessage()));
        }

        Optional<CompilationUnit> maybeCu = parseResult.getResult();
        if (maybeCu.isEmpty()) {
            return new ExtractionResult(artifacts, diagnostics);
        }

        CompilationUnit cu = maybeCu.get();
        String packageName = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");

        for (TypeDeclaration<?> type : cu.getTypes()) {
            extractTypeRecursive(module, repoRelativePath, packageName, type, artifacts);
        }
        return new ExtractionResult(artifacts, diagnostics);
    }

    private void extractTypeRecursive(
            String module,
            String filePath,
            String enclosingFqcnPrefix,
            TypeDeclaration<?> type,
            List<CodeArtifact> artifacts) {
        String fqcn =
                enclosingFqcnPrefix.isEmpty()
                        ? type.getNameAsString()
                        : enclosingFqcnPrefix + "." + type.getNameAsString();

        List<String> classBasePaths = extractMappingPaths(type);
        Map<String, Set<String>> classMappingConditions = extractMappingConditions(type);
        List<String> typeSecurity = extractSecurityAnnotations(type);
        boolean implementsCliRunner = implementsCliRunner(type);
        String typeJavadoc = extractJavadoc(type);
        LineSpan typeSpan = spanOf(type);
        String typeFingerprint = normalizedFingerprint(type);

        Map<String, String> typeMetadata = new LinkedHashMap<>();
        typeMetadata.put("fqcn", fqcn);
        typeMetadata.put("kind", typeKindName(type));
        if (!classBasePaths.isEmpty()) {
            typeMetadata.put("basePaths", String.join(",", classBasePaths));
        }

        artifacts.add(
                new CodeArtifact(
                        StableIdFactory.typeId(module, fqcn),
                        ArtifactKind.TYPE,
                        module,
                        filePath,
                        type.getNameAsString(),
                        fqcn,
                        typeJavadoc,
                        List.of(),
                        classBasePaths,
                        typeSecurity,
                        List.of(),
                        implementsCliRunner,
                        typeFingerprint,
                        typeSpan,
                        typeMetadata));

        boolean isInterface = type instanceof ClassOrInterfaceDeclaration cid && cid.isInterface();
        for (MethodDeclaration method : type.getMethods()) {
            extractMethod(
                    module,
                    filePath,
                    fqcn,
                    isInterface,
                    implementsCliRunner,
                    classBasePaths,
                    classMappingConditions,
                    typeSecurity,
                    method,
                    artifacts);
        }

        for (var member : type.getMembers()) {
            if (member instanceof TypeDeclaration<?> nestedType) {
                extractTypeRecursive(module, filePath, fqcn, nestedType, artifacts);
            }
        }
    }

    private void extractMethod(
            String module,
            String filePath,
            String ownerFqcn,
            boolean ownerIsInterface,
            boolean ownerIsCliRunner,
            List<String> classBasePaths,
            Map<String, Set<String>> classMappingConditions,
            List<String> typeSecurity,
            MethodDeclaration method,
            List<CodeArtifact> artifacts) {
        List<String> httpMethods = extractHttpMethods(method);
        List<String> methodPaths = extractMappingPaths(method);
        boolean isEndpoint = !httpMethods.isEmpty() || !methodPaths.isEmpty();
        boolean isMainMethod = isMainMethod(method);
        boolean isRunnerMethod = ownerIsCliRunner && "run".equals(method.getNameAsString());
        boolean isCliEntry = isMainMethod || isRunnerMethod;

        if (!method.isPublic() && !ownerIsInterface && !isEndpoint && !isCliEntry) {
            return;
        }

        List<String> composedPaths = composePaths(classBasePaths, methodPaths, isEndpoint);
        List<String> methodSecurity = mergeLists(typeSecurity, extractSecurityAnnotations(method));
        List<String> requestParams = extractRequestParameters(method);
        List<String> paramTypes =
                method.getParameters().stream().map(p -> p.getType().asString()).toList();

        ArtifactKind kind;
        String id;
        if (isEndpoint) {
            kind = ArtifactKind.ENDPOINT;
            String primaryMethod = httpMethods.isEmpty() ? "ANY" : httpMethods.getFirst();
            String primaryPath = composedPaths.isEmpty() ? "/" : composedPaths.getFirst();
            List<String> mappingConditions =
                    combineMappingConditions(
                            classMappingConditions, extractMappingConditions(method));
            id = StableIdFactory.endpointId(module, primaryMethod, primaryPath, mappingConditions);
        } else if (isCliEntry) {
            kind = ArtifactKind.CLI_ENTRYPOINT;
            id = StableIdFactory.cliEntryPointId(module, ownerFqcn, method.getNameAsString());
        } else {
            kind = ArtifactKind.METHOD;
            id = StableIdFactory.methodId(module, ownerFqcn, method.getNameAsString(), paramTypes);
        }

        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("ownerFqcn", ownerFqcn);
        metadata.put("returnType", method.getType().asString());
        if (method.getAnnotationByName("Bean").isPresent()) {
            metadata.put("springBean", "true");
        }

        artifacts.add(
                new CodeArtifact(
                        id,
                        kind,
                        module,
                        filePath,
                        method.getNameAsString(),
                        method.getDeclarationAsString(false, false, true),
                        extractJavadoc(method),
                        httpMethods,
                        composedPaths,
                        methodSecurity,
                        requestParams,
                        isCliEntry,
                        normalizedFingerprint(method),
                        spanOf(method),
                        metadata));
    }

    private static boolean implementsCliRunner(TypeDeclaration<?> type) {
        if (type instanceof ClassOrInterfaceDeclaration cid) {
            return cid.getImplementedTypes().stream()
                    .map(t -> t.getNameAsString())
                    .anyMatch(n -> "CommandLineRunner".equals(n) || "ApplicationRunner".equals(n));
        }
        return false;
    }

    private static boolean isMainMethod(MethodDeclaration method) {
        if (!"main".equals(method.getNameAsString()) || !method.isStatic()) {
            return false;
        }
        if (method.getParameters().size() > 1) {
            return false;
        }
        if (method.getParameters().isEmpty()) {
            return true;
        }
        String typeStr = method.getParameter(0).getType().asString();
        return typeStr.contains("String[]") || typeStr.contains("String...");
    }

    private static List<String> extractHttpMethods(MethodDeclaration method) {
        Set<String> httpMethods = new LinkedHashSet<>();
        for (AnnotationExpr ann : method.getAnnotations()) {
            String simpleName = simpleAnnotationName(ann);
            if (MAPPING_HTTP_METHODS.containsKey(simpleName)) {
                httpMethods.add(MAPPING_HTTP_METHODS.get(simpleName));
            } else if ("RequestMapping".equals(simpleName)) {
                extractRequestMappingMethods(ann, httpMethods);
            }
        }
        return List.copyOf(httpMethods);
    }

    private static void extractRequestMappingMethods(AnnotationExpr ann, Set<String> httpMethods) {
        if (ann instanceof NormalAnnotationExpr normal) {
            for (MemberValuePair pair : normal.getPairs()) {
                if ("method".equals(pair.getNameAsString())) {
                    String raw = pair.getValue().toString();
                    for (String candidate : List.of("GET", "POST", "PUT", "DELETE", "PATCH")) {
                        if (raw.contains(candidate)) {
                            httpMethods.add(candidate);
                        }
                    }
                }
            }
        }
        if (httpMethods.isEmpty()) {
            httpMethods.add("ANY");
        }
    }

    private static List<String> extractMappingPaths(NodeWithAnnotations<?> node) {
        List<String> paths = new ArrayList<>();
        for (AnnotationExpr ann : node.getAnnotations()) {
            String simpleName = simpleAnnotationName(ann);
            if (!"RequestMapping".equals(simpleName)
                    && !MAPPING_HTTP_METHODS.containsKey(simpleName)) {
                continue;
            }
            if (ann instanceof SingleMemberAnnotationExpr single) {
                collectStringExpressions(single.getMemberValue(), paths);
            } else if (ann instanceof NormalAnnotationExpr normal) {
                for (MemberValuePair pair : normal.getPairs()) {
                    String key = pair.getNameAsString();
                    if ("value".equals(key) || "path".equals(key)) {
                        collectStringExpressions(pair.getValue(), paths);
                    }
                }
            }
        }
        return paths;
    }

    private static Map<String, Set<String>> extractMappingConditions(NodeWithAnnotations<?> node) {
        Map<String, Set<String>> conditions = new LinkedHashMap<>();
        for (AnnotationExpr ann : node.getAnnotations()) {
            String simpleName = simpleAnnotationName(ann);
            if (!"RequestMapping".equals(simpleName)
                    && !MAPPING_HTTP_METHODS.containsKey(simpleName)) {
                continue;
            }
            if (ann instanceof NormalAnnotationExpr normal) {
                for (MemberValuePair pair : normal.getPairs()) {
                    String key = pair.getNameAsString();
                    if (MAPPING_CONDITION_KEYS.contains(key)) {
                        Set<String> values =
                                conditions.computeIfAbsent(key, ignored -> new TreeSet<>());
                        collectConditionValues(pair.getValue(), values);
                    }
                }
            }
        }
        return conditions;
    }

    private static List<String> combineMappingConditions(
            Map<String, Set<String>> classConditions, Map<String, Set<String>> methodConditions) {
        if (classConditions.isEmpty() && methodConditions.isEmpty()) {
            return List.of();
        }
        List<String> combined = new ArrayList<>();
        for (String key : MAPPING_CONDITION_KEYS) {
            Set<String> merged = new TreeSet<>(classConditions.getOrDefault(key, Set.of()));
            merged.addAll(methodConditions.getOrDefault(key, Set.of()));
            if (!merged.isEmpty()) {
                combined.add(key + "=" + String.join(",", merged));
            }
        }
        return List.copyOf(combined);
    }

    private static void collectConditionValues(Expression expr, Set<String> out) {
        if (expr instanceof StringLiteralExpr literal) {
            String trimmed = literal.asString().trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        } else if (expr instanceof ArrayInitializerExpr array) {
            for (Expression element : array.getValues()) {
                collectConditionValues(element, out);
            }
        } else {
            String raw = expr.toString().replaceAll("\\s+", " ").trim();
            if (!raw.isEmpty()) {
                out.add(raw);
            }
        }
    }

    private static List<String> composePaths(
            List<String> classBasePaths, List<String> methodPaths, boolean isEndpoint) {
        if (!isEndpoint) {
            return List.of();
        }
        List<String> bases = classBasePaths.isEmpty() ? List.of("") : classBasePaths;
        List<String> suffixes = methodPaths.isEmpty() ? List.of("") : methodPaths;
        Set<String> composed = new LinkedHashSet<>();
        for (String base : bases) {
            for (String suffix : suffixes) {
                composed.add(StableIdFactory.normalizePath(base + "/" + suffix));
            }
        }
        return List.copyOf(composed);
    }

    private static void collectStringExpressions(Expression expr, List<String> out) {
        if (expr instanceof StringLiteralExpr literal) {
            out.add(literal.asString());
        } else if (expr instanceof ArrayInitializerExpr array) {
            for (Expression element : array.getValues()) {
                collectStringExpressions(element, out);
            }
        }
    }

    private static List<String> extractSecurityAnnotations(NodeWithAnnotations<?> node) {
        List<String> security = new ArrayList<>();
        for (AnnotationExpr ann : node.getAnnotations()) {
            String simpleName = simpleAnnotationName(ann);
            if (SECURITY_ANNOTATIONS.contains(simpleName)) {
                security.add(ann.toString());
            }
        }
        return security;
    }

    private static List<String> extractRequestParameters(MethodDeclaration method) {
        List<String> params = new ArrayList<>();
        for (Parameter parameter : method.getParameters()) {
            List<String> matchingAnns =
                    parameter.getAnnotations().stream()
                            .filter(a ->
                                    REQUEST_PARAM_ANNOTATIONS.contains(simpleAnnotationName(a)))
                            .map(AnnotationExpr::toString)
                            .toList();
            if (!matchingAnns.isEmpty()) {
                params.add(
                        String.join(" ", matchingAnns)
                                + " "
                                + parameter.getType().asString()
                                + " "
                                + parameter.getNameAsString());
            }
        }
        return params;
    }

    private static String extractJavadoc(NodeWithJavadoc<?> node) {
        return node.getJavadoc()
                .map(jd -> jd.getDescription().toText().trim())
                .filter(s -> !s.isEmpty())
                .orElse("");
    }

    private static String normalizedFingerprint(Node node) {
        Node copy = node.clone();
        copy.removeComment();
        for (Comment comment : copy.getAllContainedComments()) {
            comment.remove();
        }
        String normalized = copy.toString().replaceAll("\\s+", " ").trim();
        return StableIdFactory.contentHash(normalized);
    }

    private static LineSpan spanOf(Node node) {
        return node.getRange()
                .map(r -> new LineSpan(r.begin.line, r.end.line))
                .orElse(new LineSpan(1, 1));
    }

    private static String simpleAnnotationName(AnnotationExpr ann) {
        String name = ann.getNameAsString();
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1) : name;
    }

    private static String typeKindName(TypeDeclaration<?> type) {
        if (type instanceof RecordDeclaration) {
            return "RECORD";
        }
        if (type instanceof EnumDeclaration) {
            return "ENUM";
        }
        if (type instanceof ClassOrInterfaceDeclaration cid && cid.isInterface()) {
            return "INTERFACE";
        }
        return "CLASS";
    }

    private static List<String> mergeLists(List<String> first, List<String> second) {
        Set<String> merged = new LinkedHashSet<>(first);
        merged.addAll(second);
        return List.copyOf(merged);
    }
}
