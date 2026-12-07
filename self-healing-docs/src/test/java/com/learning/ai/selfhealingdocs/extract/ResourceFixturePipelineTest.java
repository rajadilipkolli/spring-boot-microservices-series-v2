/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.extract;

import static org.assertj.core.api.Assertions.assertThat;

import com.learning.ai.selfhealingdocs.linking.ExactLinker;
import com.learning.ai.selfhealingdocs.markdown.MarkdownParser;
import com.learning.ai.selfhealingdocs.model.CodeArtifact.ArtifactKind;
import com.learning.ai.selfhealingdocs.model.DocumentLink.LinkMatchType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class ResourceFixturePipelineTest {

    @Test
    void shouldExtractAndLinkFromClasspathFixtures() throws IOException {
        String javaSrc =
                new ClassPathResource("fixtures/FixtureController.java.txt")
                        .getContentAsString(StandardCharsets.UTF_8);
        String mdSrc =
                new ClassPathResource("fixtures/fixture-readme.md")
                        .getContentAsString(StandardCharsets.UTF_8);

        var codeRes =
                new JavaCodeExtractor()
                        .extractFile("fixture-svc", "fixture-svc/FixtureController.java", javaSrc);
        var cfgRes =
                new ConfigSchemaExtractor()
                        .extractSingleFile(
                                "fixture-svc", "fixture-svc/FixtureController.java", javaSrc);
        var sections = new MarkdownParser().parse("fixture-svc/README.md", mdSrc);

        assertThat(codeRes.artifacts()).anyMatch(a -> a.kind() == ArtifactKind.ENDPOINT);
        assertThat(cfgRes.properties()).anyMatch(p -> "25".equals(p.resolvedDefault()));

        var links = new ExactLinker().link(codeRes.artifacts(), cfgRes.properties(), sections);
        assertThat(links)
                .anyMatch(l ->
                        l.matchType() == LinkMatchType.EXACT
                                && l.artifactId().contains("/api/fixtures/{id}"));
        assertThat(links)
                .anyMatch(l ->
                        l.matchType() == LinkMatchType.EXACT
                                && l.artifactId().contains("fixture.maxitems"));
    }
}
