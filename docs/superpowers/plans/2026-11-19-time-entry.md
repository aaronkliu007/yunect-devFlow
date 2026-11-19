# Time Entry Implementation Plan

> Execute each verified task in sequence; use the executing-plans workflow.

**Goal:** Allow a project member to register and review their own work-item time without AI.

**Architecture:** An optional time module owns its own API, service and Flyway history. It validates project access and work-item existence exclusively through their public interfaces. Each entry belongs to a single project and authenticated subject. Existing organizations, payroll and capacity are not inferred.

**Tech Stack:** Java 21, Spring JDBC, MySQL/Flyway, Vue 3, JUnit/Testcontainers and Vitest.

**Spec:** `docs/architecture/03-模块组装与数据边界规范.md` and `docs/product/inputs/01-原始功能承接清单.md` (F30).

## Constraints

- Fail closed when required project or work-item capabilities are unavailable; do not read another module's tables.
- Actor identity comes only from the verified security context; project authorization is checked for every read and write. Add an explicit project permission for logging time instead of treating read permission as write permission.
- An idempotency identifier is scoped to the project and actor; reusing it with different data is a conflict. No silent duplicates after retries.
- Validate date, positive bounded decimal hours and activity; never derive attendance, cost, organization history or individual rankings from the entry.
- First slice records and lists the current user's entries; editing, corrections, manager access and historical organizational attribution remain subsequent capabilities, not fabricated placeholders.
- Migration has its own schema history and only runs when the module is enabled.
- Unknown work-item or unauthorized access must not create an entry. Reads return only the caller's own entries even if another member can view the same project.

## Tasks

- [x] Add optional module API and persistence tests, including project isolation, authorization, exact identity, invalid input and retry conflicts.
- [x] Implement module-owned persistence and migration; run MySQL integration tests and verify only public ports are used.
- [x] Wire optional assembly, HTTP endpoints and authorization tests; verify work-item use remains available with the module disabled.
- [ ] Add a usable work-item time-entry form and personal history with preserved input on errors; verify responsive UI and no-AI workflow. Automated UI tests pass; browser-based visual inspection remains outstanding.
- [ ] Run full backend and frontend checks, inspect migration and authorization evidence, and commit the completed slice.

## Deployment and limits

- Enable using `devflow.modules.time.enabled=true` with database authorization, the project/work-item modules, and the normal OIDC resource-server configuration. The module is disabled by default and fails startup if its dependencies are missing.
- `LOG_TIME` must be granted separately to existing project members. New project creators receive it; existing project grants are not silently altered. Reading one's own entries also requires project `VIEW` access.
- The original history endpoint still returns the caller's latest 100 records. The follow-up work adds filtered keyset paging, audited corrections and voids, as well as separately authorized project reporting and correction; see `2026-11-19-time-management.md`.
- The follow-up work persists an uncertain creation request in session storage, scoped by identity and project/work item. This permits same-tab refresh and retry; closing the browser session or unavailable session storage may still lose it.
