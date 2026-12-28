# Multi-Agent Onboarding Case Reviewer

A full-stack application in which four specialised AI agents collaborate to review a
**synthetic** banking onboarding case and produce an explainable **Approve / Reject / Refer**
recommendation. The backend is Node.js + TypeScript, the frontend is React + TypeScript, and
state is persisted in SQLite.

> **Synthetic data only.** Every bundled case uses fictional names, `@example.test` email
> addresses, reserved UK drama phone numbers (`07700 900xxx`) and `SYN-…` document numbers.
> The case schema requires `isSynthetic: true`. Do not load real customer or banking data.

---

## Quick start

Requirements: **Node.js 20+** (developed and tested on Node 24), npm.

```bash
npm install
cp .env.example .env
npm run dev
```

- Frontend (Vite): <http://localhost:5173>
- Backend API: <http://localhost:4000> (Vite proxies `/api` to it)
- SQLite database: `data/app.db` (created automatically and seeded with the five synthetic
  sample cases on first start)

The default run needs **no API key**: `LLM_PROVIDER=mock` uses a deterministic rule-based
provider. To use an OpenAI-compatible model, set `LLM_PROVIDER=openai` and `OPENAI_API_KEY`
(and optionally `OPENAI_MODEL`, `OPENAI_BASE_URL`) in `.env`.

Other scripts:

| Script | Purpose |
| --- | --- |
| `npm run dev` | Run API + Vite dev server together |
| `npm run dev:server` / `npm run dev:client` | Run either side separately |
| `npm run seed` | Upsert the synthetic sample cases from `data/sample-cases/` into SQLite |
| `npm test` | Run the Vitest suite (26 tests) |
| `npm run typecheck` | `tsc --noEmit` over shared, server and client code |
| `npm run build` | Type-check and build the production frontend (`dist/client`) |
| `npm start` | Run the API without watch mode |

### Manual walkthrough

1. Pick a case in the sidebar (default: **Avery Sample** – clean case).
2. Choose an autonomy mode and click **Run review**.
3. Review the recommendation card, the action gate, the agent execution trace
   (status, verdict, confidence, attempts, findings, evidence, raw typed output) and the
   append-only audit trail.
4. In **Human approval required**, submit a human decision in the action gate.
   In **Human review only on exception**, a clean case auto-resolves; other cases escalate
   with the explicit exception reasons shown.
5. Add a case via **+ Add synthetic case** (paste JSON, upload a `.json` file, or load the
   example template).

Expected outcomes for the bundled cases (evaluated at the `.env.example` clock of
2026-12-28):

| Case | Document | Identity | Risk | Recommendation | `exception_only` outcome |
| --- | --- | --- | --- | --- | --- |
| `sample-clean-approve` | PASS | PASS | PASS (LOW) | **APPROVE** | Auto-resolved; `APPROVE_CASE` committed by `AUTO_POLICY` |
| `sample-missing-documents` | FAIL | WARN | PASS | **REFER** | Escalated to human |
| `sample-identity-mismatch` | FAIL | FAIL | PASS | **REFER** | Escalated to human |
| `sample-medium-risk-refer` | PASS | PASS | WARN (MEDIUM) | **REFER** | Escalated to human |
| `sample-sanctions-hard-stop` | PASS | PASS | FAIL (HIGH, hard stop) | **REJECT** | Escalated to human |

To see failure handling in the UI, set `SIMULATE_AGENT_FAILURE=RISK_INDICATOR` in `.env`,
restart the API and run the clean case: the risk agent is retried, recorded as `FAILED`, the
recommendation falls back to `REFER`, and the run escalates to human review.

---

## Architecture

```
┌──────────────────────────── Frontend (React + TypeScript) ───────────────────────────┐
│ Case picker / JSON upload │ Autonomy switch │ Run review │ Recommendation │ Action   │
│ Execution trace timeline  │ Findings       │ Decision panel │ Audit trail viewer     │
└───────────────────────────────────▲───────────────────────────────────┬──────────────┘
                                    │ typed REST/JSON (shared/types)    │
┌───────────────────────────────────┴───────────────────────────────────▼──────────────┐
│                              Backend (Node.js + TypeScript)                           │
│  routes/cases.ts   routes/reviews.ts                                                  │
│        │                  │                                                           │
│  CaseRepository     ReviewOrchestrator (supervisor state machine)                     │
│                           │                                                           │
│        ┌──────────────────┼───────────────────────┐                                   │
│        ▼                  ▼                       ▼                                   │
│  DocumentCompleteness  IdentityConsistency   RiskIndicator      (Phase 1, parallel)   │
│      Agent                 Agent               Agent                                  │
│        └──────────────────┴───────────┬───────────┘                                   │
│                                       ▼                                               │
│                              RecommendationAgent                (Phase 2)              │
│                                       │ structured AgentResult                       │
│                                       ▼                                               │
│                         ActionGateway (policy + autonomy gate)                         │
│                                       │                                               │
│        ReviewRun state + append-only AuditEvent log + AgentResult rows (SQLite)        │
└───────────────────────────────────────────────────────────────────────────────────────┘
                                       │
                       LLMProvider adapter: MockLLMProvider (default) | OpenAIProvider
```

- **`shared/`** – the single source of truth for domain types, Zod schemas and deterministic
  policy rules, imported by both server and client.
- **`server/`** – Express API, SQLite persistence, providers, agents, orchestrator, action
  gateway. It contains no React code.
- **`client/`** – React SPA that consumes only the typed API. It contains no agent logic.
- **Recommendation ≠ executable action.** Agents only ever emit advisory output. The
  orchestrator records a proposal (`actions.status = PROPOSED`); only `ActionGateway.commitAction`
  can mark an action `COMMITTED`, and it enforces run state, autonomy mode, authority and
  idempotency.

### Key directories

```
shared/                  types.ts, schemas.ts, policy.ts
server/src/
  agents/                contracts.ts, one file per specialist agent, registry.ts
  llm/                   adapter.ts, mockProvider.ts, openaiProvider.ts, factory.ts
  orchestrator/          orchestrator.ts (state machine, retries, audit, routing)
  gateway/               actionGateway.ts (the only place actions are committed)
  db/                    schema.sql, client.ts, repositories.ts, seed.ts
  routes/                cases.ts, reviews.ts
  app.ts, index.ts, config.ts, errors.ts
server/test/             helpers.ts + 5 Vitest suites
client/src/              App.tsx, api.ts, format.ts, styles.css, components/
data/sample-cases/       five synthetic onboarding case JSON files
```

---

## Agent responsibilities

Each agent is a module with a fixed contract: `role`, `name`, `goal`, `instructions`,
`inputSchema` (Zod, validated **before** execution), `outputSchema` (Zod, validated **after**
execution), and `run(input, ctx) → { verdict, confidence, output, reasons, evidence }`.
Agents are not bare functions: the orchestrator treats them as typed, independently
retryable, timeout-bounded units with a defined role in the dependency graph.

| Agent | Goal | Typed input | Typed output | Verdict rules | Failure behaviour |
| --- | --- | --- | --- | --- | --- |
| **Document Completeness Agent** (`DOCUMENT_COMPLETENESS`) | Verify required supporting documents are present, readable, unexpired and current | `requiredKinds`, `documents[]`, `identityExpiryDate`, `proofType`, `proofDate?`, `now` | `providedKinds`, `missing`, `unreadable`, `expired`, `stale`, `completenessScore` | `FAIL` if any required kind missing/unreadable or any doc expired; `WARN` if proof of address older than 90 days; else `PASS` | Retries, then `FAILED`; downstream recommendation becomes `REFER` |
| **Identity Consistency Agent** (`IDENTITY_CONSISTENCY`) | Cross-check identity document against customer profile, address and selfie evidence | `customer{fullName, dob}`, `identity{…}`, `address{matchesIdentityAddress}`, `now` | `nameMatch`, `dobMatch`, `expired`, `addressConsistent`, `selfieProvided`, `mismatches[]`, `confidence` | `FAIL` on name/DOB mismatch or expired ID; `WARN` on address inconsistency or missing selfie; else `PASS` | Same as above |
| **Risk Indicator Agent** (`RISK_INDICATOR`) | Score basic financial-crime/onboarding risk indicators into a band | `riskIndicators{pep, sanctionsHit, highRiskCountry, adverseMedia, priorRejections}`, `employment{…}` | `riskScore` 0–100, `band` LOW/MEDIUM/HIGH, `factors[]`, `hardStop` | `FAIL` if `hardStop` (sanctions) or band HIGH; `WARN` if MEDIUM; `PASS` if LOW | Same as above |
| **Recommendation Agent** (`RECOMMENDATION`) | Synthesise the three typed upstream `AgentResult`s into one explainable proposal. **It never executes anything.** | `{ documentCompleteness, identityConsistency, riskIndicator }` (each a full `AgentResult`) | `recommendation`, `rationale[]`, `basis[]`, `confidence`, `requiresHumanAction`, `policyNotes[]` | Deterministic policy in `shared/policy.ts`: hard stop → `REJECT`; any upstream not OK → `REFER`; any FAIL/WARN → `REFER`; all OK+PASS → `APPROVE`. A **policy guard** overrides any LLM draft that disagrees and records `POLICY_GUARD` | Safe fallback: if the agent fails, the orchestrator synthesises `REFER` (or `REJECT` if an independent hard stop exists), marks the result `DEGRADED` with `SAFE_FALLBACK` |

Explainability: every result carries human-readable `reasons`, `evidence` field references,
confidence, timing, attempt count and provider. The recommendation lists the contribution of
each agent and policy notes (`RULE_ALL_PASS`, `RULE_UPSTREAM_WARN`, `RULE_DEGRADED_INPUT`,
`RULE_HARD_STOP`, …).

### How the AI/mock boundary works

- `LLMProvider.generate({ role, instructions, input })` returns structured analysis.
- `MockLLMProvider` (default) computes the analysis with transparent deterministic rules, so
  the whole workflow is reproducible offline.
- `OpenAIProvider` (optional) sends the same agent instructions + JSON input to an
  OpenAI-compatible endpoint in JSON mode.
- **Either way**, the agent validates the returned object with its Zod `outputSchema`, computes
  the verdict with deterministic policy code, and the recommendation policy guard can override
  the draft. The AI proposes; deterministic policy and the ActionGateway dispose.

---

## Workflow and orchestration

`ReviewOrchestrator` is a custom supervisor implementing an explicit state machine.

### Run states

```
RUNNING ──► AWAITING_HUMAN_DECISION          (human_approval mode, always)
   │   └──► ESCALATED_AWAITING_HUMAN         (exception_only mode, exception raised)
   │   └──► AUTO_RESOLVED                    (exception_only mode, clean APPROVE, action committed)
   │   └──► FAILED                           (unexpected execution error)
AWAITING_* ──(human decision)──► HUMAN_RESOLVED  (action committed by HUMAN)
```

### Phases and hand-offs

1. **Run start** – case loaded and validated, `ReviewRun` inserted, `RUN_STARTED` audited.
2. **Phase 1 (parallel)** – `DOCUMENT_COMPLETENESS`, `IDENTITY_CONSISTENCY` and
   `RISK_INDICATOR` receive purpose-built, individually typed inputs and run concurrently.
3. **Phase 2 (synthesis)** – the `RECOMMENDATION` agent receives the complete typed
   `AgentResult` objects (including status, errors, errors' retryability, confidence, reasons
   and evidence). Its own input is validated against a schema of three `AgentResult`s.
4. **Action proposal** – `proposeAction` creates `actions` row with status `PROPOSED` and
   audits `ACTION_PROPOSED`.
5. **Routing** – based on autonomy mode and policy (below).
6. **Human decision (when waiting)** – a decision is validated, recorded in `human_decisions`,
   audited, then handed to `ActionGateway.commitAction` with `HUMAN` authority. The action is
   committed (possibly overriding the agent's proposal, which is flagged), the run becomes
   `HUMAN_RESOLVED`, and `RUN_COMPLETED` is audited.

### Termination conditions (explicit)

- All four agents have a final result (`OK`, `DEGRADED` or `FAILED`) and a recommendation
  proposal exists; then the run either resolves automatically or parks/escalates for a human.
- A human decision is recorded → `HUMAN_RESOLVED`.
- Any exception escapes handling → run marked `FAILED` with `RUN_FAILED` audit event.
- A single review accepts **at most one** human decision and **one** committed action.

### Failure, retry and degradation policy

- **Input validation failure** – agent is not invoked; result `FAILED` with `INVALID_INPUT`
  (non-retryable, attempt 0).
- **Per-attempt timeout** (`AGENT_TIMEOUT_MS`, default 5s) – error code `AGENT_TIMEOUT`.
- **Retries** – up to `AGENT_MAX_RETRIES` (default 2) additional attempts with linear backoff
  (`AGENT_RETRY_BACKOFF_MS × attempt`) for retryable errors (timeouts, invalid/missing model
  output, simulated/provider failures).
- **Provider fallback** – when a real provider fails all attempts and `enableMockFallback` is
  on (default), the deterministic mock produces the output and the result is marked `DEGRADED`
  with the original error preserved.
- **Permanent failure** – result stored as `FAILED` with `output: null`, error code/message and
  attempt count. The orchestrator never crashes; the recommendation agent and policy guard
  convert missing input into `REFER` (never `APPROVE`).
- **Recommendation agent failure** – safe fallback recommendation (`REFER`, or `REJECT` when
  an independent hard stop was already verified), result marked `DEGRADED` / `SAFE_FALLBACK`.
- **Action gateway block** – if an automatic commit is unexpectedly rejected, the run fails
  safe to `ESCALATED_AWAITING_HUMAN` with the gateway reason in `exceptionReasons`.

### Audit trail

Every transition appends an immutable `audit_events` row: `RUN_STARTED`, `AGENT_STARTED`,
`AGENT_ATTEMPT_FAILED`, `AGENT_RETRY`, `AGENT_FALLBACK`, `AGENT_FALLBACK_FAILED`,
`AGENT_COMPLETED` / `AGENT_DEGRADED` / `AGENT_FAILED`, `RECOMMENDATION_FALLBACK`,
`RECOMMENDATION_PRODUCED`, `ACTION_PROPOSED`, `ACTION_BLOCKED`, `ACTION_COMMITTED`,
`AWAITING_HUMAN_DECISION`, `EXCEPTION_ESCALATED`, `AUTO_RESOLVED`, `HUMAN_DECISION_RECORDED`,
`RUN_COMPLETED`, `RUN_FAILED`. The UI shows the full trail with expandable payloads.

---

## Autonomy modes

| Mode | Behaviour | Observable proof |
| --- | --- | --- |
| `human_approval` | Every run stops at `AWAITING_HUMAN_DECISION`. Action stays `PROPOSED`. Nothing is executed until `POST /api/reviews/:id/decision` records a human decision; that decision is authoritative (may override the proposal). | No `ACTION_COMMITTED` event before a human decision; action stays `PROPOSED` |
| `exception_only` | If the recommendation is `APPROVE`, all four results are `OK`, and `requiresHumanAction` is false, the run commits the proposed action via `AUTO_POLICY` and becomes `AUTO_RESOLVED`. Any other outcome (REFER, REJECT, WARN/FAIL verdict, degraded/failed agent, low confidence) raises explicit exception reasons, parks at `ESCALATED_AWAITING_HUMAN`, and commits nothing. | Clean case → `AUTO_RESOLVED` + `COMMITTED by AUTO_POLICY`; non-clean clearly lists `EXCEPTION_ESCALATED` reasons |

Mode is selected per run in the UI/API (`autonomyMode`) with `DEFAULT_AUTONOMY_MODE` as the
fallback. The same workflow and safety checks apply in both modes.

### ActionGateway (recommendation vs executable action)

`server/src/gateway/actionGateway.ts` is the only module that can commit an action:

- only `PROPOSED` actions can be committed;
- `AUTO_POLICY` commits are allowed only when mode is `exception_only`, run is still
  `RUNNING`, recommendation is `APPROVE` and `requiresHumanAction` is false;
- `HUMAN` commits are allowed only when the run is awaiting a human decision;
- idempotency key `runId:commit` is unique, so one run can never commit twice;
- every block is audited (`ACTION_BLOCKED`) and surfaced as HTTP 409.

---

## API

| Method & path | Description |
| --- | --- |
| `GET /api/health` | Liveness check |
| `GET /api/cases` | List cases |
| `GET /api/cases/:id` | Get one case |
| `POST /api/cases` | Create a case from JSON (Zod-validated; `isSynthetic` must be `true`; id/createdAt generated) |
| `POST /api/reviews` | `{ caseId, autonomyMode? }` → runs the orchestrator synchronously, returns the full `ReviewRunDetail` (run, case, agent results, audit events, human decisions, action, exception reasons) |
| `GET /api/reviews?caseId=` | List runs (optionally by case) |
| `GET /api/reviews/:id` | Full review detail |
| `POST /api/reviews/:id/decision` | `{ decision: APPROVE\|REJECT\|REFER, actor, reason? }` → records decision and commits the action; `409` if the run is not awaiting a human |

Errors use `{ error: { code, message, issues? } }` with appropriate 400/404/409/500 statuses.

---

## Database and sample data

SQLite schema in `server/src/db/schema.sql`:

- `cases (id, payload_json, created_at)`
- `review_runs (id, case_id, autonomy_mode, status, recommendation_json, created_at, finished_at)`
- `agent_results (id, run_id, agent, status, result_json, created_at)`
- `audit_events (id, run_id, type, payload_json, at)` — append-only
- `human_decisions (id, run_id, actor, decision, reason, created_at)`
- `actions (id, run_id, proposed_type, committed_type, status, committed_by, idempotency_key UNIQUE, created_at, committed_at)`

`server/src/db/seed.ts` validates and loads `data/sample-cases/*.json`. `npm run seed` upserts
them; the API also seeds automatically when the `cases` table is empty. The five bundled JSON
files cover: clean approval, missing/unreadable documents, identity mismatch + expired ID,
sanctions hard stop, and medium risk (adverse media + prior rejection).

---

## Frontend

React + TypeScript SPA (Vite) with a typed API client (`client/src/api.ts`):

- **Sidebar** – synthetic case list, create/upload case form (JSON paste, `.json` upload, example
  template), autonomy mode selector, **Run review**, and run history per case.
- **Case data tab** – customer profile, identity, address, employment, documents table and
  basic risk indicators.
- **Review tab** – run status banner, recommendation card (decision, confidence, rationale,
  per-agent basis, policy notes), action gate / decision panel (commissioned action vs
  proposal, exception reasons, human decision form, decision history), agent execution trace
  (status, verdict, confidence, duration, attempt, provider, findings, evidence, raw output),
  and audit trail with expandable payloads.
- Selecting a case automatically opens its most recent run; finished runs remain inspectable.

---

## Tests

`npm test` runs 26 Vitest tests across five suites:

| Suite | Coverage |
| --- | --- |
| `contracts.test.ts` | Sample cases validate and are synthetic; document verdict policy; approve-only-when-all-clean policy; **policy guard overrides an LLM draft to REFER when an upstream agent failed**; hard stop still yields REJECT with a failed upstream |
| `orchestrator.test.ts` | Clean case auto-resolution in `exception_only` via the gateway; human approval parking and successful human decision; human override; duplicate decision blocked; all non-clean samples escalate without commitment; hard stop still rejects when another agent fails |
| `failure.test.ts` | Retries → `FAILED` → safe `REFER`; degraded run parked for human; recommendation-agent failure → safe fallback; hanging agent timed out without hanging the review; provider failure → `DEGRADED` mock fallback; out-of-schema model output rejected |
| `gateway.test.ts` | Auto commit blocked in `human_approval`; no double commit; invalid/unknown human decisions rejected |
| `api.test.ts` | HTTP health/cases/creation/validation/malformed JSON; full run + decision + duplicate 409 flow; 404s; `exception_only` escalation response |

Tests use an in-memory SQLite database and a fixed evaluation clock (`2026-12-28`).

---

## Assumptions

- All data is synthetic; the schema enforces `isSynthetic: true` and the HTTP boundary rejects
  anything else. No external identity, sanctions or document-OCR services are integrated.
- The bundled deterministic mock provider is an acceptable "AI implementation" for this
  exercise; the same agent contracts work with the optional OpenAI adapter.
- Policy thresholds are illustrative: 90-day proof-of-address freshness, risk weights
  (sanctions 60, PEP 35, high-risk country 25, adverse media 20, prior rejections 10 each up
  to 20, unemployed 10), composite risk bands (LOW < 25 ≤ MEDIUM < 60 ≤ HIGH), approval
  confidence floor 0.8.
- A review run executes synchronously inside the HTTP request; 60-minute scope does not
  require a job queue.
- Single-node SQLite deployment; one process owns the database file.
- Human decisions are authenticated by caller-supplied actor name/email only (no auth system).

## Completed functionality

- [x] Create, upload or select a synthetic onboarding case (preloaded list, JSON paste/upload,
      API creation, Zod validation, enforced synthetic flag)
- [x] Case data covers profile, identity, address, employment/company, supporting documents
      and basic risk indicators
- [x] Four specialised agents with explicit goals, typed inputs/outputs and responsibilities
- [x] Supervisor/orchestrator owns the workflow, parallel phase, hand-offs and state machine
- [x] Typed, Zod-validated structured outputs passed between agents
- [x] Final recommendation APPROVE / REJECT / REFER with rationale and per-agent basis
- [x] Execution trace, findings, evidence, raw outputs and audit trail in the UI
- [x] Graceful handling of failure: timeouts, retries, degraded provider fallback, failed
      agent results, recommendation fallback, out-of-schema output rejection
- [x] Two autonomy modes with distinct, observable behaviour and explicit escalation reasons
- [x] Recommendation separated from executable action; single ActionGateway with policy,
      authority and idempotency checks; human overrides flagged
- [x] Append-only audit events for every transition
- [x] Synthetic sample onboarding data + schema + seed script
- [x] Automated tests (26) and a milestone-based git history
- [x] README covering architecture, agents, workflow, assumptions, limitations, security,
      productionisation and autonomy progression

## Known limitations

- Mock provider is rule-based, not a real language model; the optional OpenAI adapter is
  implemented and schema-validated but not exercised by the automated tests (no key in CI).
- Synchronous runs, single process, SQLite; no async job queue or distributed workers.
- No authentication/authorisation; `actor` is self-declared. No RBAC/4-eyes enforcement.
- Reviews are immutable snapshots; the same case can be reviewed repeatedly and each run is
  independent (no linkage to prior decisions beyond `priorRejections` in case data).
- No real OCR, sanctions screening, address verification or audit log tamper-evidence.
- Sample cases are anchored around December 2026; without pinning `REVIEW_CLOCK`, the
  90-day proof-of-address freshness check will eventually mark the clean sample as `WARN`.
- In-memory UI state is lost on refresh (persisted data reloads from the API).
- Free-text `reason` is not parsed for policy overrides – human decisions are authoritative
  by design, and overrides are merely recorded/flagged.

## Security considerations

- Synthetic-only guardrail: `isSynthetic` literal `true` in the Zod case schema; sample data
  uses reserved fictional identifiers only.
- Every API input and every agent input/output is Zod-validated; cross-site JSON injection of
  unexpected shapes is rejected at the boundary.
- No secrets in the repo; `.env` is git-ignored and `.env.example` contains placeholders.
- Action execution is gated: agents cannot write actions; gateway checks state, mode,
  authority and idempotency; all blocks and commits are audited.
- Safety-by-default: failed or missing agent output can only reduce autonomy (REFER with
  human action), never produce an automatic approval.
- Append-only audit events and separate `human_decisions` table support after-the-fact review.
- Upload/JSON body limited to 1 MB; no file paths are accepted or executed on the server.
- CORS is open for local development; productionisation would restrict origins.
- Logging does not print request bodies or secrets.

## How the solution would be productionised

- **Database**: move to PostgreSQL with migrations; keep the append-only audit table in a
  write-once store (e.g. WORM/object storage or append-only DB role); indexes on `run_id`,
  `case_id`, `status` as already modelled.
- **Asynchronous processing**: API returns `202` + run id; a durable queue (e.g. SQS/BullMQ)
  drives the orchestrator; workers scale horizontally; idempotent run creation; SSE/WebSocket
  streams run progress to the UI.
- **LLM providers**: keep the adapter; add provider timeouts/rate limiting, cost and token
  accounting, per-agent model selection, prompt/version pinning, and deterministic fallback.
  Schema-validate every output and keep deterministic policy guards after AI output.
- **Security**: OIDC/SSO authentication, RBAC (reviewer, senior reviewer, admin), 4-eyes
  approval for high-risk overrides, signed/time-limited decision tokens, CSRF protection,
  restricted CORS, rate limiting, secrets manager/KMS, encryption at rest/in transit,
  tamper-evident audit hashing and retention policies, PII redaction before any external LLM
  call.
- **Operations**: structured logs with trace IDs per run/agent, OpenTelemetry traces and
  metrics (agent latency/error/retry rates, auto-resolution rate, override rate), dashboards
  and alerts, health/readiness probes, containerisation (Docker/Helm), CI running typecheck,
  tests and build, dependency scanning, backup/restore drills.
- **Data**: retention and deletion workflows, synthetic data generator for load tests,
  evaluation datasets for agent and policy regression tests, versioned policy configuration
  and feature flags.

## How autonomy could be increased safely over time

1. **Shadow mode** – run agents alongside existing manual review, record recommendations
   without acting; compare against human decisions and calibrate thresholds/prompts.
2. **Assist mode** – `human_approval` for all (implemented today): humans decide every case,
   recommendations and rationale are advisory.
3. **Exception-only for a narrow band** – auto-resolve only the simplest clean, low-risk
   cases (implemented today, with hard stops and any warning/degradation unliftably
   escalated). Start with a canary cohort/feature flag and a kill switch.
4. **Widen the auto-resolve band** – lower thresholds progressively per segment, backed by
   measured override rate, false-approve rate and escalation precision; keep non-overridable
   hard stops (sanctions/PEP) and mandatory human escalation for degraded agents forever.
5. **Policy/feature-flag control plane** – move thresholds and mode selection into audited,
   versioned configuration; require dual approval to change; staged rollout and instant
   rollback.
6. **Continuous evaluation** – sample auto-resolved cases for QA, feed override reasons back
   into evaluation sets, monitor drift, and require periodic recertification of autonomy
   bands. Never allow automatic approval when any agent is degraded, has low confidence, or
   raises any warning.

## AI development tools and personal decisions (complete before submitting)

> Edit this section so it accurately describes your own session.

- **AI tools used:** e.g. Claude Code (implementation, boilerplate, test scaffolding) and/or
  Codex, GitHub Copilot, etc. — list what you actually used.
- **Reviewed and validated personally:** e.g. the agent contracts, the policy guard rules,
  the ActionGateway invariants, the autonomy-mode state transitions, the retry/timeout and
  termination conditions, the closure that a failed agent can never yield APPROVE, and the
  test cases for those paths.
- **Decisions made personally:** e.g. choosing a custom TypeScript orchestrator over a
  framework; keeping recommendation and executable action in separate tables/modules;
  choosing SQLite for zero-setup reproducibility; selecting the deterministic mock provider
  as the default with an optional OpenAI adapter; defining the policy thresholds and hard
  stop rules; designing the two autonomy modes and the escalation logic; specifying the audit
  event taxonomy and the failure/fallback strategy; defining the Zod boundary validation and
  test plan.
