/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.markdown;

import com.learning.ai.selfhealingdocs.linking.StableIdFactory;
import com.learning.ai.selfhealingdocs.model.LineSpan;
import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.MarkdownReference;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.ReferenceType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.Heading;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.springframework.stereotype.Component;

/**
 * Parses Markdown with CommonMark source spans and GFM tables, preserving exact section and
 * descendant line spans plus line-numbered technical references.
 */
@Component
public class MarkdownParser {

    private static final Pattern ENDPOINT_PATTERN =
            Pattern.compile("(?:\\b(?:GET|POST|PUT|DELETE|PATCH)\\s+)?(/[A-Za-z0-9_./{}-]{2,})");
    private static final Pattern CONFIG_KEY_PATTERN =
            Pattern.compile("\\b([a-z][a-z0-9-]*(?:\\.[a-z][a-z0-9-]*){1,})\\b");
    private static final Pattern CODE_SYMBOL_PATTERN =
            Pattern.compile(
                    "\\b(?:[A-Za-z_$][\\w$]*\\.)*[A-Z][\\w$]*#[A-Za-z_$][\\w$]*\\b|\\b(?:com|org|io)\\.[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+\\b|\\b[A-Z][A-Za-z0-9]+(?:Controller|Service|Properties|Configuration|Repository|Runner|Client|Handler|Filter)\\b");
    private static final String DEFAULT_KEY = "([`]?[A-Za-z][A-Za-z0-9_.-]*[`]?)";
    private static final Pattern DEFAULT_STATEMENT =
            Pattern.compile(
                    "^\\s*(?:(?:the\\s+)?default\\s+(?:(?:value\\s+)?for\\s+)?"
                            + DEFAULT_KEY
                            + "(?:\\s+is\\s+|\\s*[:=]\\s*)|"
                            + DEFAULT_KEY
                            + "\\s+defaults\\s+to\\s+)(.+)$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern FILE_PATH_PATTERN =
            Pattern.compile(
                    "(?<![A-Za-z0-9_])([A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)+\\.(?:java|yml|yaml|properties|xml|md|sh|ps1)|(?:[A-Za-z0-9_.-]+/)*(?:pom\\.xml|Dockerfile|action\\.yml))");
    private static final Pattern CLI_COMMAND_PATTERN =
            Pattern.compile(
                    "(?:\\./mvnw|\\.\\\\mvnw\\.cmd|docker\\s+compose|java\\s+-jar|mvn\\s+)[A-Za-z0-9_.:/\\-= ]*");
    private static final Pattern VERSION_PATTERN =
            Pattern.compile(
                    "(?:Spring[_ ]Boot|Spring[_ ]Cloud|Java)[\\s:\\-*]*([0-9]+(?:\\.[0-9]+){1,2}\\+?)",
                    Pattern.CASE_INSENSITIVE);

    private final Parser parser;

    public MarkdownParser() {
        this.parser =
                Parser.builder()
                        .extensions(List.of(TablesExtension.create()))
                        .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
                        .build();
    }

    private record HeadingNode(
            int level, String text, String slug, String headingPath, String id, int startLine) {}

    public List<MarkdownSection> parse(String repoRelativePath, String markdownContent) {
        if (markdownContent == null || markdownContent.isEmpty()) {
            return List.of();
        }
        String[] lines = markdownContent.split("\\R", -1);
        int totalLines = lines.length;
        Node document = parser.parse(markdownContent);

        List<HeadingNode> headings = collectHeadings(repoRelativePath, document);
        List<MarkdownSection> sections = new ArrayList<>();

        if (headings.isEmpty()) {
            LineSpan span = new LineSpan(1, totalLines);
            String raw = sliceLines(lines, span);
            sections.add(
                    new MarkdownSection(
                            StableIdFactory.markdownSectionId(repoRelativePath, List.of("root"), 1),
                            repoRelativePath,
                            0,
                            "Document Root",
                            "Document Root",
                            "root",
                            span,
                            span,
                            raw,
                            extractReferences(document, lines, span)));
            return sections;
        }

        if (headings.getFirst().startLine() > 1) {
            LineSpan preambleSpan = new LineSpan(1, headings.getFirst().startLine() - 1);
            String preambleRaw = sliceLines(lines, preambleSpan);
            if (!preambleRaw.isBlank()) {
                sections.add(
                        new MarkdownSection(
                                StableIdFactory.markdownSectionId(
                                        repoRelativePath, List.of("preamble"), 1),
                                repoRelativePath,
                                0,
                                "Preamble",
                                "Preamble",
                                "preamble",
                                preambleSpan,
                                preambleSpan,
                                preambleRaw,
                                extractReferences(document, lines, preambleSpan)));
            }
        }

        for (int i = 0; i < headings.size(); i++) {
            HeadingNode current = headings.get(i);
            int ownEnd =
                    (i + 1 < headings.size())
                            ? Math.max(current.startLine(), headings.get(i + 1).startLine() - 1)
                            : totalLines;

            int descendantEnd = totalLines;
            for (int j = i + 1; j < headings.size(); j++) {
                if (headings.get(j).level() <= current.level()) {
                    descendantEnd = Math.max(current.startLine(), headings.get(j).startLine() - 1);
                    break;
                }
            }

            LineSpan ownSpan = new LineSpan(current.startLine(), ownEnd);
            LineSpan descendantSpan = new LineSpan(current.startLine(), descendantEnd);
            String rawContent = sliceLines(lines, ownSpan);
            List<MarkdownReference> refs = extractReferences(document, lines, ownSpan);

            sections.add(
                    new MarkdownSection(
                            current.id(),
                            repoRelativePath,
                            current.level(),
                            current.text(),
                            current.headingPath(),
                            current.slug(),
                            ownSpan,
                            descendantSpan,
                            rawContent,
                            refs));
        }
        return sections;
    }

    private List<HeadingNode> collectHeadings(String repoRelativePath, Node document) {
        List<HeadingNode> collected = new ArrayList<>();
        Deque<HeadingNode> stack = new ArrayDeque<>();
        Map<String, Integer> slugPathCounts = new HashMap<>();

        for (Node block = document.getFirstChild(); block != null; block = block.getNext()) {
            if (!(block instanceof Heading heading)) {
                continue;
            }
            int level = heading.getLevel();
            String text = extractText(heading).trim();
            String slug = StableIdFactory.toSlug(text);
            int startLine =
                    heading.getSourceSpans().isEmpty()
                            ? 1
                            : heading.getSourceSpans().getFirst().getLineIndex() + 1;

            while (!stack.isEmpty() && stack.peek().level() >= level) {
                stack.pop();
            }

            List<String> breadcrumbSlugs = new ArrayList<>();
            List<String> breadcrumbTitles = new ArrayList<>();
            Deque<HeadingNode> reverse = new ArrayDeque<>();
            for (HeadingNode ancestor : stack) {
                reverse.push(ancestor);
            }
            for (HeadingNode ancestor : reverse) {
                breadcrumbSlugs.add(ancestor.slug());
                breadcrumbTitles.add(ancestor.text());
            }
            breadcrumbSlugs.add(slug);
            breadcrumbTitles.add(text);

            String breadcrumbKey = String.join("/", breadcrumbSlugs);
            int ordinal = slugPathCounts.merge(breadcrumbKey, 1, Integer::sum);
            String id =
                    StableIdFactory.markdownSectionId(repoRelativePath, breadcrumbSlugs, ordinal);
            String headingPath = String.join(" > ", breadcrumbTitles);

            HeadingNode node = new HeadingNode(level, text, slug, headingPath, id, startLine);
            stack.push(node);
            collected.add(node);
        }
        return collected;
    }

    private List<MarkdownReference> extractReferences(
            Node document, String[] lines, LineSpan span) {
        Set<MarkdownReference> refs = new LinkedHashSet<>();

        document.accept(
                new AbstractVisitor() {
                    @Override
                    public void visit(FencedCodeBlock fenced) {
                        List<SourceSpan> spans = fenced.getSourceSpans();
                        if (spans.isEmpty()) {
                            return;
                        }
                        int start = spans.getFirst().getLineIndex() + 1;
                        if (start < span.startLine() || start > span.endLine()) {
                            return;
                        }
                        String info = fenced.getInfo() == null ? "" : fenced.getInfo().trim();
                        if ("mermaid".equalsIgnoreCase(info)) {
                            refs.add(
                                    new MarkdownReference(
                                            ReferenceType.MERMAID_BLOCK,
                                            "mermaid",
                                            start,
                                            fenced.getLiteral()
                                                    .lines()
                                                    .findFirst()
                                                    .orElse("mermaid")));
                        }
                    }

                    @Override
                    public void visit(Code code) {
                        int line =
                                code.getSourceSpans().isEmpty()
                                        ? span.startLine()
                                        : code.getSourceSpans().getFirst().getLineIndex() + 1;
                        if (line >= span.startLine() && line <= span.endLine()) {
                            scanTextForReferences(code.getLiteral(), line, refs);
                        }
                    }
                });

        for (int lineNum = span.startLine();
                lineNum <= Math.min(span.endLine(), lines.length);
                lineNum++) {
            scanTextForReferences(lines[lineNum - 1], lineNum, refs);
        }
        return List.copyOf(refs);
    }

    /** Returns explicit default claims by line offset within the supplied section Markdown. */
    public Map<Integer, String> documentedDefaults(String markdown, String canonicalKey) {
        String[] lines = markdown.split("\\R", -1);
        Map<Integer, String> defaults = new HashMap<>();
        parser.parse(markdown)
                .accept(
                        new AbstractVisitor() {
                            @Override
                            public void visit(Paragraph paragraph) {
                                for (SourceSpan span : paragraph.getSourceSpans()) {
                                    int line = span.getLineIndex();
                                    Matcher statement =
                                            DEFAULT_STATEMENT.matcher(
                                                    lines[line].substring(span.getColumnIndex()));
                                    if (statement.matches()) {
                                        String key =
                                                statement.group(1) != null
                                                        ? statement.group(1)
                                                        : statement.group(2);
                                        if (matchesConfigKey(key, canonicalKey)) {
                                            String value = statement.group(3).strip();
                                            if (value.endsWith(".")) {
                                                value = value.substring(0, value.length() - 1);
                                            }
                                            if (value.length() >= 2
                                                    && value.startsWith("`")
                                                    && value.endsWith("`")) {
                                                value = value.substring(1, value.length() - 1);
                                            }
                                            defaults.put(line, value);
                                        }
                                    }
                                }
                            }

                            @Override
                            public void visit(CustomBlock block) {
                                if (!(block instanceof TableBlock table)) {
                                    visitChildren(block);
                                    return;
                                }
                                collectTableDefaults(table, canonicalKey, defaults);
                            }
                        });
        return defaults;
    }

    private static void collectTableDefaults(
            TableBlock table, String canonicalKey, Map<Integer, String> defaults) {
        Node header = table.getFirstChild();
        if (header == null || header.getNext() == null) {
            return;
        }
        List<String> columns = tableCells(header.getFirstChild());
        int defaultColumn = -1;
        int keyColumn = -1;
        for (int i = 0; i < columns.size(); i++) {
            switch (columns.get(i).toLowerCase(Locale.ROOT)) {
                case "default", "default value" -> {
                    if (defaultColumn != -1) {
                        return;
                    }
                    defaultColumn = i;
                }
                case "property",
                        "key",
                        "config key",
                        "configuration key",
                        "configuration property" -> {
                    if (keyColumn != -1) {
                        return;
                    }
                    keyColumn = i;
                }
                default -> {}
            }
        }
        if (defaultColumn == -1 || keyColumn == -1) {
            return;
        }
        for (Node row = header.getNext().getFirstChild(); row != null; row = row.getNext()) {
            List<String> cells = tableCells(row);
            if (Math.max(defaultColumn, keyColumn) < cells.size()
                    && !row.getSourceSpans().isEmpty()
                    && matchesConfigKey(cells.get(keyColumn), canonicalKey)) {
                defaults.put(
                        row.getSourceSpans().getFirst().getLineIndex(), cells.get(defaultColumn));
            }
        }
    }

    private static List<String> tableCells(Node row) {
        List<String> cells = new ArrayList<>();
        for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext()) {
            cells.add(extractText(cell).strip());
        }
        return cells;
    }

    private static boolean matchesConfigKey(String text, String canonicalKey) {
        String key = text.replace("`", "").strip();
        return CONFIG_KEY_PATTERN.matcher(key).matches()
                && StableIdFactory.canonicalizeConfigKey(key).equals(canonicalKey);
    }

    private static void scanTextForReferences(
            String text, int lineNumber, Set<MarkdownReference> refs) {
        if (text == null || text.isBlank()) {
            return;
        }
        matchPattern(text, lineNumber, ENDPOINT_PATTERN, 1, ReferenceType.ENDPOINT_PATH, refs);
        matchPattern(text, lineNumber, CONFIG_KEY_PATTERN, 1, ReferenceType.CONFIG_KEY, refs);
        matchPattern(text, lineNumber, CODE_SYMBOL_PATTERN, 0, ReferenceType.CODE_SYMBOL, refs);
        matchPattern(text, lineNumber, FILE_PATH_PATTERN, 1, ReferenceType.FILE_PATH, refs);
        matchPattern(text, lineNumber, CLI_COMMAND_PATTERN, 0, ReferenceType.CLI_COMMAND, refs);

        Matcher versionMatcher = VERSION_PATTERN.matcher(text);
        while (versionMatcher.find()) {
            String snippet = versionMatcher.group(0).trim();
            refs.add(
                    new MarkdownReference(
                            ReferenceType.DEPENDENCY_VERSION,
                            versionMatcher.group(1),
                            lineNumber,
                            snippet));
        }
    }

    private static void matchPattern(
            String text,
            int lineNumber,
            Pattern pattern,
            int group,
            ReferenceType type,
            Set<MarkdownReference> refs) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String target = matcher.group(group).trim();
            if (type == ReferenceType.CONFIG_KEY && isLikelyFileOrVersion(target)) {
                continue;
            }
            if (type == ReferenceType.ENDPOINT_PATH && isLikelyFilePath(target)) {
                continue;
            }
            String snippet = matcher.group(0).trim();
            refs.add(new MarkdownReference(type, target, lineNumber, snippet));
            int separator = target.indexOf('#');
            if (type == ReferenceType.CODE_SYMBOL && separator > 0) {
                refs.add(
                        new MarkdownReference(
                                type, target.substring(0, separator), lineNumber, snippet));
            }
        }
    }

    private static boolean isLikelyFileOrVersion(String token) {
        return token.endsWith(".java")
                || token.endsWith(".yml")
                || token.endsWith(".yaml")
                || token.endsWith(".properties")
                || token.endsWith(".xml")
                || token.endsWith(".md")
                || token.endsWith(".html")
                || token.matches("^[0-9.]+$");
    }

    private static boolean isLikelyFilePath(String token) {
        return token.endsWith(".java")
                || token.endsWith(".yml")
                || token.endsWith(".yaml")
                || token.endsWith(".xml")
                || token.endsWith(".md")
                || token.endsWith(".png")
                || token.startsWith("//");
    }

    private static String extractText(Node node) {
        StringBuilder sb = new StringBuilder();
        node.accept(
                new AbstractVisitor() {
                    @Override
                    public void visit(Text text) {
                        sb.append(text.getLiteral());
                    }

                    @Override
                    public void visit(Code code) {
                        sb.append(code.getLiteral());
                    }
                });
        return sb.toString();
    }

    private static String sliceLines(String[] lines, LineSpan span) {
        int startIdx = Math.max(0, span.startLine() - 1);
        int endIdx = Math.min(lines.length, span.endLine());
        if (startIdx >= endIdx) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = startIdx; i < endIdx; i++) {
            if (i > startIdx) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }
}
