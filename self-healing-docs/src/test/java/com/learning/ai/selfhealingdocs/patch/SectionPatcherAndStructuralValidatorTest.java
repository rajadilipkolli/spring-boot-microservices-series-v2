/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.patch;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.model.CorrectionProposal;
import com.learning.ai.selfhealingdocs.model.CorrectionProposal.TextEdit;
import java.util.List;
import org.junit.jupiter.api.Test;

class SectionPatcherAndStructuralValidatorTest {

    private final StructuralValidator structuralValidator = new StructuralValidator();

    @Test
    void shouldPreserveWhitespaceCrlfHeadingsTablesAndFencesInsideSpan() {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setChangedLineRatioThreshold(0.50);
        SectionPatcher patcher = new SectionPatcher(props);

        String originalFile =
                "# Catalog\r\n"
                        + "\r\n"
                        + "## Endpoints\r\n"
                        + "\r\n"
                        + "| Method | Path |\r\n"
                        + "| :--- | :--- |\r\n"
                        + "| `GET` | `/api/v1/catalog` |\r\n"
                        + "\r\n"
                        + "```bash\r\n"
                        + "curl http://localhost:18080/api/v1/catalog\r\n"
                        + "```\r\n"
                        + "\r\n"
                        + "## Footer\r\n"
                        + "Keep untouched `/api/v1/catalog` outside span.\r\n";

        CorrectionProposal proposal =
                new CorrectionProposal(
                        List.of(
                                new TextEdit(
                                        "`/api/v1/catalog`", "`/api/v2/catalog`", "Updated path"),
                                new TextEdit(
                                        "http://localhost:18080/api/v1/catalog",
                                        "http://localhost:18080/api/v2/catalog",
                                        "Updated example")),
                        "Update endpoint to v2",
                        false,
                        false);

        // Section span for ## Endpoints is lines 3..12
        var patch = patcher.applyPatch(originalFile, 3, 12, proposal);

        assertThat(patch.applied()).isTrue();
        assertThat(patch.exceedsChangedLineRatio()).isFalse();
        assertThat(patch.patchedFileContent()).contains("\r\n");
        assertThat(patch.patchedFileContent())
                .contains("| `GET` | `/api/v2/catalog` |")
                .contains("curl http://localhost:18080/api/v2/catalog")
                .contains("Keep untouched `/api/v1/catalog` outside span.");

        var structural =
                structuralValidator.validate(
                        originalFile, patch.patchedFileContent(), 3, 12, patch.patchedSection());
        assertThat(structural.valid()).isTrue();
        assertThat(structural.violations()).isEmpty();
    }

    @Test
    void shouldRejectAmbiguousOrMissingMatchesAndFlagHighChangedLineRatio() {
        SelfHealingProperties props = new SelfHealingProperties();
        props.setChangedLineRatioThreshold(0.25);
        SectionPatcher patcher = new SectionPatcher(props);

        String doc =
                """
                ## Section
                line one
                line two
                line three
                line four
                """;
        var highRatio =
                patcher.applyPatch(
                        doc,
                        1,
                        5,
                        new CorrectionProposal(
                                List.of(
                                        new TextEdit("line one", "LINE 1", "r1"),
                                        new TextEdit("line two", "LINE 2", "r2")),
                                "Two edits",
                                false,
                                false));
        assertThat(highRatio.applied()).isTrue();
        assertThat(highRatio.exceedsChangedLineRatio()).isTrue();

        String duplicateDoc = "## S\nfoo\nfoo\n";
        var ambiguous =
                patcher.applyPatch(
                        duplicateDoc,
                        1,
                        3,
                        new CorrectionProposal(
                                List.of(new TextEdit("foo", "bar", "ambiguous")),
                                "Ambiguous",
                                false,
                                false));
        assertThat(ambiguous.applied()).isFalse();
        assertThat(ambiguous.failureReason()).contains("Ambiguous");
    }

    @Test
    void shouldFailStructuralValidationOnHeadingTableFenceOrSpanBreakage() {
        String original =
                """
                # Title

                ## Table Section

                | A | B |
                | :--- | :--- |
                | 1 | 2 |

                ```java
                int x = 1;
                ```

                ## Next
                untouched
                """;

        // 1. Heading tree modified
        String changedHeading = original.replace("## Table Section", "### Table Section");
        assertThat(
                        structuralValidator
                                .validate(original, changedHeading, 3, 12, changedHeading)
                                .valid())
                .isFalse();

        // 2. Table column count modified
        String changedTable = original.replace("| 1 | 2 |", "| 1 | 2 | 3 |");
        assertThat(
                        structuralValidator
                                .validate(original, changedTable, 3, 12, changedTable)
                                .valid())
                .isFalse();

        // 3. Unbalanced fence
        String unbalancedFence = original.replace("```\n\n## Next", "\n## Next");
        assertThat(
                        structuralValidator
                                .validate(original, unbalancedFence, 3, 12, unbalancedFence)
                                .valid())
                .isFalse();

        // 4. Out-of-span edit
        String outsideSpan = original.replace("untouched", "modified outside");
        assertThat(
                        structuralValidator
                                .validate(original, outsideSpan, 3, 12, "## Table Section")
                                .valid())
                .isFalse();
    }
}
