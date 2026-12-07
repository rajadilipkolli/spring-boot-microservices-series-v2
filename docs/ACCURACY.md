# Self-Healing Docs Accuracy Evaluation

This document describes the evaluation harness in `self-healing-docs/src/test/resources/golden-cases.json` and `AccuracyEvaluationIntTest`.

## Dataset Composition (13 Reproducible Cases)

| Category | Count | Cases |
| :--- | :--- | :--- |
| `REAL_DRIFT` | 2 | `real-drift-root-readme-boot-version` (4.1.2 vs 4.2.0), `real-drift-catalog-readme-boot-version` (2025.1.4 vs 2026.0.0) |
| `SEEDED_POSITIVE` | 5 | `seeded-pos-api-endpoint-path`, `seeded-pos-config-default`, `seeded-pos-security-annotation`, `seeded-pos-removed-cli-symbol`, `seeded-pos-mermaid-architecture` |
| `NEGATIVE` | 5 | `neg-whitespace-reformat`, `neg-javadoc-comment-only`, `neg-test-only-change`, `neg-doc-already-updated`, `neg-private-helper-refactor` |
| `EXPECTED_FALSE_NEGATIVE` | 1 | `expected-fn-docker-compose-port` (Docker Compose port change outside Java/Spring extractors) |

## Evaluation Metrics & Rubric

- **Section-Level Metrics**: Precision, Recall, F1, Accuracy over `expectedStale` vs `predictedStale`.
- **Auto-Fix Quality Metrics**: Auto-Fix Precision (`expectedAutoFix` among predicted `AUTO_FIX`) and Structural Pass Rate (`structuralValid`).
- **Human Rubric (1–5)**: `Accuracy` (technical correctness), `Minimalism` (span-scoped diff), `Readability` (clear Markdown/prose).

## Running Live Evaluation

```bash
OLLAMA_API_KEY=local ./mvnw -pl self-healing-docs verify -Dit.test=AccuracyEvaluationIntTest
```

> **Note:** `GoldenDatasetAndMetricsTest` runs deterministically in every `./mvnw verify` build. Live LLM scores are generated into `self-healing-docs/target/accuracy-report.md` when `AccuracyEvaluationIntTest` runs against a live Ollama + `pgvector` environment; copy the generated per-case table and demo screenshots here after executing the live evaluation.
