/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.markdown;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.model.MarkdownSection;
import com.learning.ai.selfhealingdocs.model.MarkdownSection.ReferenceType;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarkdownParserTest {

    private final MarkdownParser parser = new MarkdownParser();

    @Test
    void shouldBuildHeadingTreePreserveSpansAndDisambiguateCollidingSlugs() {
        String md =
                """
                # Catalog Service

                Intro line.

                ## Endpoints

                | Method | Path | Property |
                | :--- | :--- | :--- |
                | `GET` | `/catalog-service/api/catalog` | `application.inventory-service-url` |

                ### Examples

                Run `./mvnw spring-boot:run` via `CatalogController`.

                ## Endpoints

                Duplicate heading name under root.
                """;

        List<MarkdownSection> sections = parser.parse("catalog-service/README.md", md);

        assertThat(sections).hasSize(4);

        MarkdownSection root = sections.get(0);
        assertThat(root.ownSpan().startLine()).isEqualTo(1);
        assertThat(root.ownSpan().endLine()).isEqualTo(4);
        assertThat(root.descendantSpan().startLine()).isEqualTo(1);
        assertThat(root.descendantSpan().endLine()).isEqualTo(18);

        MarkdownSection firstEndpoints = sections.get(1);
        assertThat(firstEndpoints.id())
                .isEqualTo("doc:section:catalog-service/README.md#catalog-service/endpoints");
        assertThat(firstEndpoints.ownSpan().startLine()).isEqualTo(5);
        assertThat(firstEndpoints.ownSpan().endLine()).isEqualTo(10);
        assertThat(firstEndpoints.descendantSpan().endLine()).isEqualTo(14);
        assertThat(firstEndpoints.references())
                .anyMatch(r ->
                        r.type() == ReferenceType.ENDPOINT_PATH
                                && r.target().equals("/catalog-service/api/catalog")
                                && r.lineNumber() == 9);
        assertThat(firstEndpoints.references())
                .anyMatch(r ->
                        r.type() == ReferenceType.CONFIG_KEY
                                && r.target().equals("application.inventory-service-url")
                                && r.lineNumber() == 9);

        MarkdownSection secondEndpoints = sections.get(3);
        assertThat(secondEndpoints.id())
                .isEqualTo("doc:section:catalog-service/README.md#catalog-service/endpoints~2");
    }
}
