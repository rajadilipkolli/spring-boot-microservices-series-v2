/***
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
***/
package com.learning.ai.selfhealingdocs.linking;

import com.learning.ai.selfhealingdocs.model.MappingDocument;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Persists and loads {@code mapping.json} using Jackson 3. */
@Component
public class MappingStore {

    private final JsonMapper jsonMapper;

    public MappingStore(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper.rebuild().enable(SerializationFeature.INDENT_OUTPUT).build();
    }

    public Path save(Path outputFile, MappingDocument document) throws IOException {
        Path parent = outputFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        jsonMapper.writeValue(outputFile.toFile(), document);
        return outputFile;
    }

    public MappingDocument load(Path inputFile) throws IOException {
        return jsonMapper.readValue(inputFile.toFile(), MappingDocument.class);
    }
}
