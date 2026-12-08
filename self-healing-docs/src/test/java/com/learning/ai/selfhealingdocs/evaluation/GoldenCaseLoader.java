/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.evaluation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public class GoldenCaseLoader {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public List<GoldenCase> load(String resourcePath) throws IOException {
        String json =
                new ClassPathResource(resourcePath).getContentAsString(StandardCharsets.UTF_8);
        return jsonMapper.readValue(json, new TypeReference<List<GoldenCase>>() {});
    }
}
