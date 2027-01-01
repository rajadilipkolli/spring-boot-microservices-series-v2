# Instructions
Please refer to the `AI.md` file in the root of the project for all rules, architectural guidelines, and project-specific instructions.

## Specification-Driven Development (SDD) — Always Required
- **Specification First**: Before modifying or implementing features in any microservice, always read its specification under `docs/sdd/services/<service>/` (e.g., `docs/sdd/services/catalog-service/README.md`).
- **Implementation Workflow**: Follow the 7-step process in `docs/sdd/guidelines/implementation-workflow.md`.
- **Same-PR Reconciliation**: Whenever code, config, API, or behavior changes, update the matching SDD docs and tests in the same change so SDDs stay up to date.
- **Defects vs Proposals**: Document suspected code defects as current behavior with an open question (`<SVC>-Q-<NNN>`); keep proposed fixes in `<SVC>-PROP-<NNN>` until approved.
