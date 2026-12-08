/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import java.util.ArrayList;
import java.util.List;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.Heading;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.springframework.stereotype.Component;

/**
 * Verifies structural integrity after patching: CommonMark parsing, unchanged heading tree,
 * unchanged GFM table column counts, balanced code fences, and strict span containment.
 */
@Component
public class StructuralValidator {

    public record StructuralCheckResult(boolean valid, List<String> violations) {}

    private record HeadingKey(int level, String text) {}

    private final Parser parser =
            Parser.builder()
                    .extensions(List.of(TablesExtension.create()))
                    .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
                    .build();

    public StructuralCheckResult validate(
            String originalFileContent,
            String patchedFileContent,
            int sectionStartLine,
            int sectionEndLine,
            String patchedSection) {
        List<String> violations = new ArrayList<>();
        if (patchedFileContent == null || patchedFileContent.isBlank()) {
            return new StructuralCheckResult(false, List.of("Patched file content is empty"));
        }

        Node origDoc;
        Node patchedDoc;
        try {
            origDoc = parser.parse(originalFileContent);
            patchedDoc = parser.parse(patchedFileContent);
        } catch (RuntimeException e) {
            return new StructuralCheckResult(
                    false, List.of("Markdown parse failure: " + e.getMessage()));
        }

        List<HeadingKey> origHeadings = collectHeadings(origDoc);
        List<HeadingKey> patchedHeadings = collectHeadings(patchedDoc);
        if (!origHeadings.equals(patchedHeadings)) {
            violations.add("Heading tree changed after patch");
        }

        List<List<Integer>> origTableCols = collectTableColumnCounts(origDoc);
        List<List<Integer>> patchedTableCols = collectTableColumnCounts(patchedDoc);
        if (!origTableCols.equals(patchedTableCols)
                || !collectRawTablePipeCounts(originalFileContent)
                        .equals(collectRawTablePipeCounts(patchedFileContent))) {
            violations.add("GFM table count or column counts changed after patch");
        }

        if (!areFencesBalanced(patchedSection) || !areFencesBalanced(patchedFileContent)) {
            violations.add("Unbalanced fenced code blocks detected");
        }

        if (!isContainedInSpan(
                originalFileContent, patchedFileContent, sectionStartLine, sectionEndLine)) {
            violations.add("Patched content modified lines outside the target section span");
        }

        return new StructuralCheckResult(violations.isEmpty(), List.copyOf(violations));
    }

    private static List<HeadingKey> collectHeadings(Node doc) {
        List<HeadingKey> headings = new ArrayList<>();
        doc.accept(
                new AbstractVisitor() {
                    @Override
                    public void visit(Heading heading) {
                        StringBuilder text = new StringBuilder();
                        heading.accept(
                                new AbstractVisitor() {
                                    @Override
                                    public void visit(Text node) {
                                        text.append(node.getLiteral());
                                    }

                                    @Override
                                    public void visit(Code node) {
                                        text.append(node.getLiteral());
                                    }
                                });
                        headings.add(new HeadingKey(heading.getLevel(), text.toString().trim()));
                    }
                });
        return headings;
    }

    private static List<List<Integer>> collectTableColumnCounts(Node doc) {
        List<List<Integer>> tables = new ArrayList<>();
        doc.accept(
                new AbstractVisitor() {
                    @Override
                    public void visit(CustomBlock block) {
                        if (block instanceof TableBlock table) {
                            List<Integer> rowCols = new ArrayList<>();
                            collectRows(table, rowCols);
                            tables.add(rowCols);
                        } else {
                            super.visit(block);
                        }
                    }
                });
        return tables;
    }

    private static void collectRows(Node node, List<Integer> rowCols) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof TableRow row) {
                int cols = 0;
                for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext()) {
                    if (cell instanceof TableCell) {
                        cols++;
                    }
                }
                rowCols.add(cols);
            } else {
                collectRows(child, rowCols);
            }
        }
    }

    private static List<Integer> collectRawTablePipeCounts(String markdown) {
        List<Integer> counts = new ArrayList<>();
        boolean inFence = false;
        for (String line : markdown.split("\\R", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence;
                continue;
            }
            if (!inFence && trimmed.startsWith("|") && trimmed.endsWith("|")) {
                int pipes = 0;
                for (int i = 0; i < trimmed.length(); i++) {
                    if (trimmed.charAt(i) == '|') {
                        pipes++;
                    }
                }
                counts.add(Math.max(0, pipes - 1));
            }
        }
        return counts;
    }

    static boolean areFencesBalanced(String markdown) {
        if (markdown == null || markdown.isEmpty()) {
            return true;
        }
        String activeFenceChar = null;
        int activeFenceLen = 0;
        for (String line : markdown.split("\\R", -1)) {
            String trimmed = line.stripLeading();
            String fenceChar = null;
            if (trimmed.startsWith("```")) {
                fenceChar = "`";
            } else if (trimmed.startsWith("~~~")) {
                fenceChar = "~";
            }
            if (fenceChar == null) {
                continue;
            }
            int len = countLeading(trimmed, fenceChar.charAt(0));
            if (activeFenceChar == null) {
                activeFenceChar = fenceChar;
                activeFenceLen = len;
            } else if (activeFenceChar.equals(fenceChar)
                    && len >= activeFenceLen
                    && trimmed.substring(len).isBlank()) {
                activeFenceChar = null;
                activeFenceLen = 0;
            }
        }
        return activeFenceChar == null;
    }

    private static int countLeading(String text, char c) {
        int i = 0;
        while (i < text.length() && text.charAt(i) == c) {
            i++;
        }
        return i;
    }

    private static boolean isContainedInSpan(
            String originalFileContent,
            String patchedFileContent,
            int sectionStartLine,
            int sectionEndLine) {
        String[] origLines = originalFileContent.replace("\r\n", "\n").split("\n", -1);
        String[] patchedLines = patchedFileContent.replace("\r\n", "\n").split("\n", -1);
        if (sectionStartLine < 1 || sectionEndLine > origLines.length) {
            return false;
        }

        int prefixCount = sectionStartLine - 1;
        if (patchedLines.length < prefixCount) {
            return false;
        }
        for (int i = 0; i < prefixCount; i++) {
            if (!origLines[i].equals(patchedLines[i])) {
                return false;
            }
        }

        int suffixCount = origLines.length - sectionEndLine;
        if (patchedLines.length < prefixCount + suffixCount) {
            return false;
        }
        for (int i = 0; i < suffixCount; i++) {
            String origSuffix = origLines[origLines.length - 1 - i];
            String patchedSuffix = patchedLines[patchedLines.length - 1 - i];
            if (!origSuffix.equals(patchedSuffix)) {
                return false;
            }
        }
        return true;
    }
}
