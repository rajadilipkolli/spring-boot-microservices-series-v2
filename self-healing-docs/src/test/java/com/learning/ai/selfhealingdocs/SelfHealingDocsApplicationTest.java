/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.learning.ai.selfhealingdocs.cli.PipelineService;
import com.learning.ai.selfhealingdocs.config.SelfHealingProperties;
import com.learning.ai.selfhealingdocs.linking.MappingStore;
import com.learning.ai.selfhealingdocs.model.DocumentLink;
import com.learning.ai.selfhealingdocs.model.MappingDocument;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.WebApplicationContext;

@ActiveProfiles("test")
@SpringBootTest(
        properties = {
            "self-healing.repo-root=..",
            "self-healing.output-dir=self-healing-docs/target/test-mapping",
            "self-healing.semantic-linking-enabled=false"
        })
class SelfHealingDocsApplicationTest {

    @Autowired private ConfigurableApplicationContext applicationContext;

    @Autowired private PipelineService pipelineService;

    @Autowired private MappingStore mappingStore;

    @Autowired private SelfHealingProperties properties;

    @Test
    void shouldStartInNonWebModeAndProduceThreeRequiredRepositoryLinks() throws IOException {
        assertThat(
                        applicationContext
                                .getEnvironment()
                                .getProperty("spring.main.web-application-type"))
                .isEqualTo("none");
        assertThat(applicationContext).isNotInstanceOf(WebApplicationContext.class);
        assertThatThrownBy(() -> Class.forName("org.springframework.web.servlet.DispatcherServlet"))
                .isInstanceOf(ClassNotFoundException.class);

        MappingDocument mapping = pipelineService.runIndexAndLink();
        Path mappingPath =
                Path.of("..")
                        .toAbsolutePath()
                        .normalize()
                        .resolve(properties.getOutputDir())
                        .resolve("mapping.json");
        assertThat(mappingPath).exists();

        MappingDocument reloaded = mappingStore.load(mappingPath);
        assertThat(reloaded.schemaVersion()).isEqualTo(MappingDocument.CURRENT_SCHEMA_VERSION);
        assertThat(reloaded.artifacts()).isNotEmpty();
        assertThat(reloaded.configProperties()).isNotEmpty();
        assertThat(reloaded.sections()).isNotEmpty();

        assertThat(reloaded.links()).anySatisfy(SelfHealingDocsApplicationTest::assertCatalogLink);
        assertThat(reloaded.links())
                .anySatisfy(SelfHealingDocsApplicationTest::assertApiGatewayLink);
        assertThat(reloaded.links())
                .anySatisfy(SelfHealingDocsApplicationTest::assertInventoryLink);
        assertThat(mapping.links()).hasSameSizeAs(reloaded.links());
    }

    private static void assertCatalogLink(DocumentLink link) {
        assertThat(link.sectionId()).contains("catalog-service/README.md");
        assertThat(link.artifactId()).contains("catalog-service");
    }

    private static void assertApiGatewayLink(DocumentLink link) {
        assertThat(link.sectionId()).contains("api-gateway/ReadMe.md");
        assertThat(link.artifactId()).contains("api-gateway");
    }

    private static void assertInventoryLink(DocumentLink link) {
        assertThat(link.sectionId()).contains("inventory-service");
        assertThat(link.artifactId()).contains("inventory-service");
    }
}
