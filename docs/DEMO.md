# Self-Healing Docs Demo Walkthrough (3 Minutes)

## 3-Minute Recording Segments

| Segment | Timestamp | Scenario & Commands | Expected Observable Result |
| :--- | :--- | :--- | :--- |
| 1. Architecture & Index | `0:00 – 0:45` | Show `self-healing-docs/` structure, `.github/actions/self-healing-docs/action.yml`, and run `./mvnw -pl self-healing-docs clean verify` | Non-web CLI startup, `mapping.json` generated with repository links |
| 2. Auto-Fix Correction PR & Auto-Merge | `0:45 – 1:30` | Push branch `demo/self-healing-docs/autofix-endpoint` modifying a controller endpoint path without updating `README.md` | Action opens `docs(self-healing):` correction PR targeting the feature head branch, enables auto-merge (when permitted), and updates `SELF_HEALING_DOCS_MARKER` comment |
| 3. Complexity & `TODO` Review | `1:30 – 2:15` | Push branch `demo/self-healing-docs/mermaid-review` affecting a Mermaid section | Complexity gate (`MERMAID_EDIT`) blocks auto-fix and posts `TODO(self-healing-docs):` draft in PR comment |
| 4. No-Action Filter & Full Scan | `2:15 – 3:00` | Push branch `demo/self-healing-docs/whitespace-noop` + trigger `workflow_dispatch` (`scan_mode=full`) | Whitespace/Javadoc PR filtered with 0 stale sections; full scan evaluates all linked sections and uploads `mapping.json` + `report.md` |

## Demo Artifacts (Populate After Manual PR Runs)

- **Recorded Video**: _Pending manual recording link_
- **Screenshots**: Capture correction PR diff, `SELF_HEALING_DOCS_MARKER` comment with `TODO` draft, no-action workflow summary, and `workflow_dispatch` full-scan artifact upload; close `demo/self-healing-docs/*` PRs without merging to `main`.
