# Self-Healing Docs (`self-healing-docs`)

Span-preserving code-to-documentation drift analyzer and guarded GitHub Docker Action built with Java 25, Spring Boot 4.2.0, Spring AI 2.1.0 (Ollama + `pgvector`), JavaParser, CommonMark, JGit, and hub4j.

---

## Architecture & Core Classes

| Component | Package / Class | Responsibility |
| :--- | :--- | :--- |
| CLI Entry & Orchestrator | `cli.ActionRunner`, `cli.PipelineService` | Non-web `action` profile runner (`SpringApplication.exit` `0`/`1`) orchestrating indexing, diffing, verification, patching, reporting, and publishing |
| Code & Config Extractors | `extract.JavaCodeExtractor`, `extract.ConfigSchemaExtractor`, `extract.RepoScanner` | JavaParser (`JAVA_25`) AST + fingerprint extraction (without compiling target sources) and relaxed-binding Spring config extraction (`initializer -> app override -> ${ENV:default}`) |
| Markdown Span Parser | `markdown.MarkdownParser` | CommonMark parser with `IncludeSourceSpans` and GFM tables building heading trees, own/descendant spans, and line-numbered references |
| Linking & Persistence | `linking.StableIdFactory`, `linking.ExactLinker`, `linking.SemanticLinker`, `linking.LinkingEngine`, `linking.MappingStore` | Line-independent IDs, module-scoped exact matching first, SHA-256 content-hash deduplicated `nomic-embed-text` + `pgvector` fallback, and Jackson 3 `mapping.json` persistence |
| Git Diff & Ranking | `diff.GitDiffService`, `diff.ChangeDetectionService`, `diff.CandidateBuilder` | JGit tree diff + `RenameDetector` + full blob reads, test/whitespace/Javadoc filtering, deterministic mismatch detection, and `max-sections` ranking |
| Verification & Patching | `verify.StalenessVerifier`, `patch.CorrectionGenerator`, `patch.SectionPatcher`, `patch.StructuralValidator`, `patch.CorrectionValidator`, `patch.RepairRouter` | Temperature `0` `ChatClient` + `BeanOutputConverter` verification/validation, exact-once section patching, CommonMark structural checks, and complexity/confidence gating |
| Delivery & Reporting | `github.GitHubPublisher`, `report.SummaryWriter` | Guarded single-commit correction PRs targeting original PR head branch, conditional auto-merge, `SELF_HEALING_DOCS_MARKER` PR comment upsert, `report.md`, and delimited Action outputs |

---

## Configuration & Environment Variables

| Env Var | Property (`self-healing.*` / `spring.*`) | Default | Purpose |
| :--- | :--- | :--- | :--- |
| `SELF_HEALING_MODE` | `self-healing.mode` | `index` | `index`, `pr`, or `full` (`workflow_dispatch`) |
| `SELF_HEALING_CHAT_MODEL` | `self-healing.chat-model` | `llama3.2` | Ollama chat model for verifier, generator, and validator |
| `SELF_HEALING_EMBEDDING_MODEL` | `self-healing.embedding-model` | `nomic-embed-text` | Ollama embedding model (`768` dimensions) |
| `OLLAMA_BASE_URL` | `spring.ai.ollama.base-url` | `http://localhost:11434` | Ollama API base URL |
| `PGVECTOR_JDBC_URL` | `spring.datasource.url` | `jdbc:postgresql://localhost:5432/self_healing_docs` | PostgreSQL `pgvector` JDBC URL |
| `PGVECTOR_USER` / `PGVECTOR_PASSWORD` | `spring.datasource.username` / `password` | `postgres` / `postgres` | Database credentials |
| `PGVECTOR_TABLE_NAME` | `spring.ai.vectorstore.pgvector.table-name` | `self_healing_docs_vectors` | Vector store table |
| `SELF_HEALING_CONFIDENCE_THRESHOLD` | `self-healing.confidence-threshold` | `0.80` | Minimum confidence in `[0, 1]` for auto-fix PRs |
| `SELF_HEALING_MAX_SECTIONS` | `self-healing.max-sections` | `10` | Max ranked sections evaluated per run |
| `SELF_HEALING_CHANGED_LINE_RATIO_THRESHOLD` | `self-healing.changed-line-ratio-threshold` | `0.35` | Max changed-line ratio before routing to draft review |
| `SELF_HEALING_AUTO_MERGE` | `self-healing.auto-merge` | `false` | Enable GraphQL auto-merge on correction PRs if policy permits |
| `SELF_HEALING_MERGE_METHOD` | `self-healing.merge-method` | `SQUASH` | `MERGE`, `SQUASH`, or `REBASE` |

---

## Local Commands

```bash
# Format, build, and run unit + repository mapping verification
./mvnw -pl self-healing-docs spotless:apply clean verify

# Run key-gated live pgvector + Ollama evaluation tests (requires Docker + OLLAMA_API_KEY)
OLLAMA_API_KEY=local ./mvnw -pl self-healing-docs verify -Dit.test=PgVectorLinkingIntTest,AccuracyEvaluationIntTest
```

---

## GitHub Action Installation & Security

Reference the repository Action at a released tag (e.g., `v1.0.0`):

```yaml
permissions:
  contents: write
  pull-requests: write

services:
  pgvector:
    image: pgvector/pgvector:pg17
    env:
      POSTGRES_DB: self_healing_docs
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: postgres
    ports:
      - 5432:5432

steps:
  - uses: actions/checkout@v7
    with:
      fetch-depth: 0
  - uses: rajadilipkolli/spring-boot-microservices-series-v2/.github/actions/self-healing-docs@self-healing-docs-v1.0.0
    with:
      github-token: ${{ secrets.GITHUB_TOKEN }}
      ollama-base-url: ${{ secrets.OLLAMA_BASE_URL }}
      pgvector-jdbc-url: jdbc:postgresql://localhost:5432/self_healing_docs
```

### Security & Loop Guards

- **Same-repository guard**: `.github/workflows/self-healing-docs-analyze.yml` skips fork PRs at the workflow level, and `GitHubPublisher` enforces summary-only mode if `forkPr` is ever true.
- **Loop prevention**: skips bot actors (`*[bot]`), branches prefixed with `self-healing-docs/`, and PR titles prefixed with `docs(self-healing):`.
- **No untrusted code execution**: JavaParser parses ASTs statically without compiling or executing target project sources.

---

## Key Architectural Decisions

1. **Span-preserving Markdown AST instead of token chunkers**: CommonMark `IncludeSourceSpans.BLOCKS_AND_INLINES` preserves exact line spans and GFM table column counts for surgical `SectionPatcher` edits.
2. **Deterministic before LLM**: AST fingerprints filter whitespace/comment/Javadoc edits, exact module-scoped linking precedes `nomic-embed-text` + `pgvector`, and deterministic endpoint/default/removed-symbol checks anchor LLM confidence.
3. **Strict auto-fix safety gates**: Auto-fix PRs are opened only when independent LLM validation approves, structural checks pass (`0.0` confidence otherwise), confidence meets `confidence-threshold`, and zero complexity rules (`MERMAID_EDIT`, `MULTIPLE_SECTIONS`, `REMOVAL_WITHOUT_REPLACEMENT`, `SEMANTIC_OR_UNITS_MISMATCH`, `VERIFIER_OR_VALIDATOR_ERROR`, `CHANGED_LINE_RATIO_EXCEEDED`) trigger.

---

## Accuracy Summary

See [docs/ACCURACY.md](../docs/ACCURACY.md) for the 13-case `golden-cases.json` evaluation suite, human 1–5 rubric, and [docs/DEMO.md](../docs/DEMO.md) for the 3-minute walkthrough script.

| Metric | Target / Status |
| :--- | :--- |
| Golden Dataset Cases | 13 cases (`2` real-drift, `5` seeded positives, `5` negatives, `1` Compose FN) |
| Offline Deterministic Suite | Verified passing (`GoldenDatasetAndMetricsTest`) |
| Live Ollama Evaluation (`AccuracyEvaluationIntTest`) | Pending live Ollama + `pgvector` run (`target/accuracy-report.md`) |
