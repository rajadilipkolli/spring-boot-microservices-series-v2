# Self-Healing Docs Demo Walkthrough (3 Minutes)

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7f95bd97ab08318c42dec7ec107ff13b6d32aecb30ee2e78c3f03deffe678048 -->

## Before Recording

- Use branches in the same repository. The analyze job runs for opened, updated, or reopened pull requests and for manual dispatches.
- Start an Ollama server reachable from the GitHub Actions runner. On that server, run `ollama pull llama3.2` and `ollama pull nomic-embed-text`, or pull the models selected by the repository variables `SELF_HEALING_CHAT_MODEL` and `SELF_HEALING_EMBEDDING_MODEL`.
- Set the GitHub Actions repository secret `OLLAMA_BASE_URL` to that server's base URL. Before opening the demo PRs, verify from the runner's network that `<base-url>/api/tags` responds and lists both models.
- To demonstrate auto-merge, set `SELF_HEALING_AUTO_MERGE=true` as a repository variable and enable auto-merge in the repository settings. The correction PR still depends on the repository's pull request permissions and rules.

## 3-Minute Recording Segments

| Segment | Timestamp | Scenario & Commands | Expected Observable Result |
| :--- | :--- | :--- | :--- |
| 1. Architecture & Index | `0:00 – 0:45` | Show `self-healing-docs/` structure, `.github/actions/self-healing-docs/action.yml`, and run `./mvnw -pl self-healing-docs clean verify` | Non-web CLI startup, `mapping.json` generated with repository links |
| 2. Auto-Fix Correction PR & Auto-Merge | `0:45 – 1:30` | Push branch `demo/self-healing-docs/autofix-endpoint` modifying a controller endpoint path without updating `README.md`, then open a pull request to `main` | Action opens `docs(self-healing):` correction PR targeting the feature head branch, enables auto-merge (when permitted), and updates `SELF_HEALING_DOCS_MARKER` comment |
| 3. Complexity & `TODO` Review | `1:30 – 2:15` | Push branch `demo/self-healing-docs/mermaid-review` affecting a Mermaid section, then open a pull request to `main` | Complexity gate (`MERMAID_EDIT`) blocks auto-fix and posts `TODO(self-healing-docs):` draft in PR comment |
| 4. No-Action Filter & Full Scan | `2:15 – 3:00` | Push branch `demo/self-healing-docs/whitespace-noop`, open a pull request to `main`, then separately trigger `workflow_dispatch` (`scan_mode=full`) | Whitespace/Javadoc PR filtered with 0 stale sections; full scan evaluates all linked sections and uploads `mapping.json` + `report.md` |

<!-- /coderabbit-ai-generated:v1 -->

## Demo Artifacts (Populate After Manual PR Runs)

- **Recorded Video**: _Pending manual recording link_
- **Screenshots**: Capture correction PR diff, `SELF_HEALING_DOCS_MARKER` comment with `TODO` draft, no-action workflow summary, and `workflow_dispatch` full-scan artifact upload; close `demo/self-healing-docs/*` PRs without merging to `main`.
