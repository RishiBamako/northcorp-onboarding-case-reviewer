# Multi-Agent Onboarding Case Reviewer — Android

A full-stack-style **Android application** (Kotlin + Jetpack Compose) in which four
specialised AI agents collaborate under a supervisor to review a **synthetic** banking
onboarding case and produce an explainable **Approve / Reject / Refer** recommendation.

> **Stack substitution:** the original brief listed React + Node.js + TypeScript + a
> relational database as mandatory. The candidate agreed with HR **before** starting to
> deliver the assignment as an Android application instead, using Kotlin/Jetpack Compose
> and Room (SQLite) as the relational store. Everything the brief asks for functionally and
> architecturally is implemented on-device with production-style Android architecture.

> **Synthetic data only.** Bundled cases use fictional names, `@example.test` emails,
> reserved UK drama phone numbers (`07700 900xxx`) and `SYN-…` document numbers. Imported
> cases are rejected unless `isSynthetic` is explicitly `true`. Never enter real customer or
> banking information.

**Quick links:** [Usage guide](USAGE.md) · [Download demo APK](https://github.com/RishiBamako/northcorp-onboarding-case-reviewer/releases/latest) · [Architecture](#2-architecture) · [Agent responsibilities](#3-agent-responsibilities) · [Setup](#5-setup-instructions) · [Tests](#7-automated-tests) · [AI disclosure](#14-ai-tool-usage-disclosure)

---

## 1. Tech stack

| Layer | Technology | Version / notes |
| --- | --- | --- |
| **Language** | Kotlin | 2.4.21 |
| **UI** | Jetpack Compose + Material 3 + Navigation Compose | Compose BOM 2026.02.01, Navigation 2.9.6 with type-safe `@Serializable` routes |
| **Architecture** | MVVM + Clean Architecture (feature / domain / data separation) | 11 Gradle modules |
| **Dependency Injection** | Hilt (Dagger) with KSP | Hilt 2.59.2, KSP 2.3.14; qualifiers `@ApplicationScope`, `@RemoteLlmConfigured`, `@HiltViewModel` |
| **Async / State** | Coroutines, Flow, StateFlow, structured concurrency | kotlinx-coroutines 1.10.2 |
| **Database** | Room (SQLite) | Room 2.8.5; exported schema, DAOs, idempotent action commit |
| **Preferences** | DataStore (Preferences) | 1.2.1 — reviewer/provider/fault-injection settings |
| **Networking** | Retrofit + OkHttp + interceptors | Retrofit 2.11.0, OkHttp 4.12.0; auth + `X-Request-Id` interceptors, BASIC-only logging |
| **Serialization** | kotlinx.serialization | 1.9.0 — typed agent contracts, Room JSON columns, audit export |
| **AI / Agents** | Custom supervisor/orchestrator in Kotlin | 4 specialist agents, deterministic `MockLlmClient` (default) + optional OpenAI-compatible `RemoteLlmClient` |
| **Testing** | JUnit4, kotlinx-coroutines-test, OkHttp MockWebServer | 40 automated tests |
| **Build** | Gradle wrapper, AGP, JDK | Gradle 9.6.0, AGP 9.5.1, JDK 17, version catalog |
| **Android SDK** | minSdk 26, targetSdk 37, compileSdk 37 | Android 8.0+ |

**Patterns and engineering practices:** clean module boundaries, typed data contracts,
repository + use-case layering, supervisor state machine, dependency injection, policy
guard, idempotent action gateway, append-only audit trail, retry/timeout/fallback handling,
fault injection for demos, deterministic offline AI with a swappable remote provider.

---

## 2. Architecture

```
┌────────────────────────────────── :app ───────────────────────────────────┐
│ MainActivity · AppNavHost (type-safe routes) · Hilt DI · BuildConfig      │
│ CaseReviewerApplication (seeds sample-data into Room on launch)           │
└───────┬──────────────────┬──────────────────┬──────────────────┬─────────┘
        │                  │                  │                  │
┌───────▼───────┐  ┌───────▼────────┐  ┌──────▼─────────┐  ┌─────▼──────────┐
│:feature:cases │  │:feature:review │  │:feature:history│  │:feature:settings│
│list/import/   │  │run controls,   │  │all runs history│  │defaults, provider│
│create case    │  │trace, gate,    │  │                │  │fault injection  │
│               │  │audit export    │  │                │  │                 │
└───────┬───────┘  └───────┬────────┘  └──────┬─────────┘  └─────┬──────────┘
        └──────────────────┴──────────────────┴──────────────────┘
                                   │
┌──────────────────────────────────▼────────────────────────────────────────┐
│                      :core:domain (pure Kotlin/JVM)                       │
│ 4 agents · ReviewOrchestrator · ActionGateway · Policy · Use cases        │
│ Repository interfaces · MockLlmClient · OrchestratorConfig                │
└───────▲──────────────────────────▲──────────────────────────▲────────────┘
        │                          │                          │
┌───────┴────────┐        ┌────────┴────────┐        ┌────────┴─────────┐
│:core:database  │        │:core:network    │        │:core:datastore   │
│Room (SQLite)   │        │Retrofit/OkHttp  │        │DataStore prefs   │
│repos + seeder  │        │RemoteLlmClient  │        │                  │
└────────────────┘        └─────────────────┘        └──────────────────┘
┌──────────────────────────────┐  ┌──────────────────────────────┐
│:core:designsystem            │  │:core:model                   │
│Material3 theme + components  │  │Typed contracts + serialization│
└──────────────────────────────┘  └──────────────────────────────┘
```

**Separation of concerns**

- `:core:model` — pure data contracts (case, agent inputs/outputs, `AgentResult<O>`,
  recommendation, run/trace/audit records). No Android or IO dependencies.
- `:core:domain` — pure Kotlin business logic: deterministic policy, four agents, supervisor
  state machine, action gateway, use cases and repository interfaces. This is the
  "backend" of the app and is unit-testable on the JVM without an emulator.
- `:core:database`, `:core:network`, `:core:datastore` — infrastructure adapters behind
  domain interfaces.
- `:feature:*` — thin MVVM UI layers; ViewModels only depend on domain use cases and
  repository interfaces. Composables are stateless/callback-driven except for their
  ViewModel binding.
- `:app` — composition root: navigation, Hilt bindings, provider selection from BuildConfig.

### Module map

| Module | Responsibility |
| --- | --- |
| `:app` | Application, MainActivity, type-safe NavHost, Hilt modules, BuildConfig env wiring |
| `:core:model` | All typed domain/agent/workflow contracts + serialization config |
| `:core:domain` | Agents, policy, orchestrator, ActionGateway, use cases, repository interfaces, mock LLM |
| `:core:database` | Room entities/DAOs/database, mappers, repository implementations, sample seeder |
| `:core:network` | OpenAI-compatible Retrofit API, DTOs, interceptors, `RemoteLlmClient`, factory |
| `:core:datastore` | Preferences DataStore settings repository |
| `:core:designsystem` | Material3 theme, pills, cards, label/value, code block, empty states |
| `:feature:cases` | Case list, JSON import (SAF picker), structured manual case creation |
| `:feature:review` | Run controls, status, recommendation, action gate, live agent trace, case data, audit export |
| `:feature:history` | All runs history with links back into review |
| `:feature:settings` | Defaults, provider mode, fault injection, actor, evaluation clock, security notes |

---

## 3. Agent responsibilities

Each agent extends `SpecialistAgent<I, O>` and owns a fixed `role`, display name, goal,
instruction prompt, strongly typed input contract (validated **before** the model call),
strongly typed output contract (decoded and range-validated **after** the model replies),
deterministic assessment/guard and evidence references. Agents are not bare functions: the
orchestrator treats them as independently retryable, timeout-bounded units with a defined
position in the dependency graph.

| Agent | Goal | Typed input → output | Verdict rules | Failure behaviour |
| --- | --- | --- | --- | --- |
| **Document Completeness Agent** (`DOCUMENT_COMPLETENESS`) | Verify required documents are present, readable, unexpired and current | `DocumentCompletenessInput` → `DocumentCompletenessOutput` (`providedKinds`, `missing`, `unreadable`, `expired`, `stale`, `completenessScore`) | `FAIL` if any required kind missing/unreadable or any doc expired; `WARN` if proof of address older than 90 days; else `PASS` | Retries with backoff; then `FAILED`; recommendation degrades to `REFER` |
| **Identity Consistency Agent** (`IDENTITY_CONSISTENCY`) | Cross-check identity document vs customer profile, address and selfie evidence | `IdentityConsistencyInput` → `IdentityConsistencyOutput` (`nameMatch`, `dobMatch`, `expired`, `addressConsistent`, `selfieProvided`, `mismatches`, `confidence`) | `FAIL` on name/DOB mismatch or expired ID; `WARN` on address inconsistency or missing selfie; else `PASS` | Same retry/timeout/failure policy |
| **Risk Indicator Agent** (`RISK_INDICATOR`) | Score basic financial-crime/onboarding risk indicators into a band | `RiskIndicatorInput` → `RiskIndicatorOutput` (`riskScore` 0–100, `band`, `factors`, `hardStop`) | `FAIL` if hard stop (sanctions) or band HIGH; `WARN` if MEDIUM; `PASS` if LOW | Same retry/timeout/failure policy |
| **Recommendation Agent** (`RECOMMENDATION`) | Synthesise the three typed upstream `AgentResult`s into one explainable proposal. **It never executes anything.** | `RecommendationAgentInput` → `RecommendationOutput` (`recommendation`, `rationale`, `basis`, `confidence`, `requiresHumanAction`, `policyNotes`) | Deterministic policy + **policy guard** overrides any unsafe model draft and records `POLICY_GUARD` | Safe fallback: orchestrator synthesises `REFER` (or `REJECT` if an independent hard stop exists), marks result `DEGRADED` with `SAFE_FALLBACK` |

All agents receive typed context (`runId`, fixed evaluation instant, `LlmClient`). Their
inputs are purpose-built subsets of the case — no agent receives raw customer data it does
not need. Output validation checks both schema (kotlinx.serialization typed decode) and
semantic ranges (e.g. scores 0–100, confidence 0–1, non-empty basis/rationale).

### AI/mock boundary

- `LlmClient.generate(LlmRequest(role, instructions, inputJson)) → LlmResponse(rawJson)`
- `MockLlmClient` (default) computes deterministic analysis using transparent rules and
  returns **raw JSON**, so agents exercise the same decode/validation/guard path as a real
  model.
- `RemoteLlmClient` sends the same instructions + JSON input to an OpenAI-compatible
  `/chat/completions` endpoint with `response_format: {"type":"json_object"}`.
- Either way the agent validates the output and deterministic policy disposes. A policy
  guard can override the model's recommendation (e.g. model says APPROVE but an upstream
  agent failed → `REFER`).

---

## 4. Workflow and orchestration

`ReviewOrchestrator` is a custom supervisor state machine.

### Run states

```
RUNNING ──► AWAITING_HUMAN_DECISION           (HUMAN_APPROVAL: always)
   │   └──► ESCALATED_AWAITING_HUMAN          (EXCEPTION_ONLY: exception raised)
   │   └──► AUTO_RESOLVED                     (EXCEPTION_ONLY: clean APPROVE committed)
   │   └──► FAILED                            (unexpected execution error)
AWAITING_* ──(human decision)──► HUMAN_RESOLVED
```

### Phases and hand-offs

1. **Start** — load case, validate `isSynthetic=true` and all case fields, resolve provider,
   insert `ReviewRun(RUNNING)`, append `RUN_STARTED`.
2. **Phase 1 (parallel)** — `DOCUMENT_COMPLETENESS`, `IDENTITY_CONSISTENCY` and
   `RISK_INDICATOR` run concurrently via structured concurrency (`coroutineScope` +
   `async`), each with its own typed input. Results are persisted and audited as they finish.
3. **Phase 2 (synthesis)** — `RECOMMENDATION` receives the complete typed `AgentResult`
   objects (status, verdict, confidence, reasons, evidence, error, metadata).
4. **Action proposal** — `ActionGateway.proposeAction` creates a `PROPOSED` action and
   audits `ACTION_PROPOSED`. Agents can never write actions.
5. **Routing** — based on autonomy mode and policy (below).
6. **Human decision (when parked)** — validated decision is recorded in `human_decisions`,
   audited, then handed to `ActionGateway.commitAction` with `HUMAN` authority. The human
   decision is authoritative and may override the proposal (flagged as `overridden`).
7. **Completion** — `AUTO_RESOLVED` / `HUMAN_RESOLVED`, action committed once, audit
   `RUN_COMPLETED`.

### Termination conditions (explicit)

- All four agents have a final `OK`, `DEGRADED` or `FAILED` result and a recommendation
  proposal exists → run auto-resolves (clean `APPROVE`, `EXCEPTION_ONLY`) or parks/escalates
  for human review.
- Agent step budget exceeded (`AGENT_MAX_STEPS`, default 30) → agent fails with
  `STEP_BUDGET_EXCEEDED`; workflow degrades to `REFER`.
- Retries exhausted (`AGENT_MAX_RETRIES`, default 2) or non-retryable error → agent `FAILED`.
- Per-attempt timeout (`AGENT_TIMEOUT_MS`, default 15 s) → `AGENT_TIMEOUT`.
- Human decision recorded → `HUMAN_RESOLVED`.
- Any unexpected exception → run marked `FAILED` with `RUN_FAILED` audit event (or
  `CancellationException` propagates and best-effort marks failure under `NonCancellable`).
- A single review accepts at most one human decision and one committed action (idempotency
  key `runId:commit`, `tryCommitAction` conditional update).

### Failure, retry and degradation policy

- **Input validation failure** — agent not invoked; `FAILED` with `INVALID_INPUT`
  (non-retryable, attempt 0).
- **Retries** — up to `maxRetries` additional attempts with linear backoff
  (`retryBackoffMs × attempt`) for retryable failures (timeouts, malformed/out-of-range
  output, provider network/5xx/429, simulated failure).
- **Provider fallback** — when a remote provider fails all attempts and `enableMockFallback`
  is on, the deterministic mock tries once; result is `DEGRADED` with the original error
  preserved (`AGENT_FALLBACK`).
- **Permanent failure** — stored as `FAILED` with `output=null`, error code/message and
  attempt count. Orchestrator never crashes; downstream policy converts missing data to
  `REFER`, never `APPROVE`.
- **Recommendation agent failure** — safe fallback recommendation (`REFER`, or `REJECT` when
  an independent hard stop was verified), marked `DEGRADED` + `SAFE_FALLBACK`.
- **Action gateway block** — if an automatic commit is unexpectedly rejected, run fails safe
  to `ESCALATED_AWAITING_HUMAN` with the gateway reason in `exceptionReasons`.

### Audit trail

Every transition appends an immutable `audit_events` row: `RUN_STARTED`, `AGENT_STARTED`,
`AGENT_ATTEMPT_FAILED`, `AGENT_RETRY`, `AGENT_FALLBACK`, `AGENT_FALLBACK_FAILED`,
`AGENT_COMPLETED`/`AGENT_DEGRADED`/`AGENT_FAILED`, `RECOMMENDATION_FALLBACK`,
`RECOMMENDATION_PRODUCED`, `ACTION_PROPOSED`, `ACTION_BLOCKED`, `ACTION_COMMITTED`,
`AWAITING_HUMAN_DECISION`, `EXCEPTION_ESCALATED`, `AUTO_RESOLVED`,
`HUMAN_DECISION_RECORDED`, `RUN_COMPLETED`, `RUN_FAILED`. The UI shows the full trail with
expandable payloads and supports sharing a pretty-printed JSON export of the full run.

### Autonomy modes

| Mode | Behaviour | Observable proof |
| --- | --- | --- |
| `HUMAN_APPROVAL` | Every run parks at `AWAITING_HUMAN_DECISION`; action remains `PROPOSED`. Nothing is executed until a reviewer submits a decision. Decision may override the proposal. | No `ACTION_COMMITTED` event before a human decision; action stays `PROPOSED` |
| `EXCEPTION_ONLY` | If recommendation is `APPROVE`, all four results are `OK`, and `requiresHumanAction=false`, the action is committed by `AUTO_POLICY` and run becomes `AUTO_RESOLVED`. Any other outcome raises explicit exception reasons, parks at `ESCALATED_AWAITING_HUMAN`, commits nothing. | Clean case → `AUTO_RESOLVED` + `COMMITTED by AUTO_POLICY`; non-clean lists `EXCEPTION_ESCALATED` reasons |

Mode is selected per run on the review screen; default comes from Settings. Both modes run
the exact same workflow, validation, retries and gateway checks.

### ActionGateway (recommendation vs executable action)

`:core:domain/gateway/ActionGateway.kt` is the only component that can commit an action:

- only `PROPOSED` actions can be committed;
- `AUTO_POLICY` commits are allowed only when mode is `EXCEPTION_ONLY`, run is `RUNNING`,
  recommendation is clean `APPROVE` and `requiresHumanAction=false`;
- `HUMAN` commits are allowed only while run is awaiting human decision;
- idempotency key `runId:commit` is unique (unique DB index + conditional `UPDATE … WHERE
  status='PROPOSED' AND idempotencyKey IS NULL`);
- every block is audited (`ACTION_BLOCKED`) and surfaced as a typed `ActionGatewayException`.

---

## 5. Setup instructions

### Requirements

- Android Studio (current stable) **or** Android SDK command-line tools
- JDK 17
- Android SDK platform 37, build-tools 37
- An emulator/device with API 26+

### Environment / secrets

The app runs out of the box with **no API key** (`MockLlmClient`, fully offline).
To enable the optional remote OpenAI-compatible provider:

```bash
cp .env.example .env           # .env is git-ignored and read by the Gradle build
# Fill in .env (or export the variables, or use local.properties):
#   LLM_BASE_URL=https://api.openai.com/v1
#   LLM_API_KEY=sk-...
#   LLM_MODEL=gpt-4o-mini
#   AGENT_MAX_RETRIES=2
#   AGENT_TIMEOUT_MS=15000
#   AGENT_RETRY_BACKOFF_MS=150
#   AGENT_MAX_STEPS=30
```

Gradle reads process environment variables first, then `.env` in the project root, then
`local.properties` (which is also used for `sdk.dir`), and bakes the values into
`BuildConfig` (`LLM_BASE_URL`, `LLM_API_KEY`, `LLM_MODEL`, `AGENT_*`). `.env.example` is
the template for `.env`; Android itself has no runtime `.env` loader. Rebuild after
editing config (`./gradlew :app:assembleDebug`). Never commit `.env`, `local.properties`
or real keys.

### Build, install, test

```bash
# Build debug APK
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk

# Install on a running emulator/device
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Unit tests (domain + network)
./gradlew :core:domain:test :core:network:testDebugUnitTest
# or everything
./gradlew test
```

Open the folder in Android Studio and press Run for the same result.

### Manual walkthrough

1. First launch seeds the five synthetic cases from `sample-data/` into Room.
2. Pick a case (default clean sample: **Avery Sample**). The review screen opens.
3. Choose an autonomy mode (`Human approval` / `Exception only`) and tap **Run review**.
4. Watch the live execution trace (status, verdict, confidence, attempts, provider,
   findings, evidence, expandable raw typed output).
5. Inspect the **Recommendation** card (decision, confidence, basis, policy notes) and
   **Action gate** (proposed vs committed action, exception reasons, decision form).
6. In `Human approval`, submit Approve / Refer / Reject with an actor and optional reason.
   In `Exception only`, a clean case auto-resolves; other cases show why they escalated.
7. **Case data** tab shows profile, identity, address, employment, documents and risk
   indicators. **Audit** tab shows append-only events with expandable payloads and
   **Share audit JSON**.
8. To demonstrate failure handling: Settings → **Fault injection** → choose an agent, then
   run the clean case. You will see retries, the failed/degraded result, safe `REFER`
   escalation and audit events.
9. Settings also exposes default autonomy mode, provider mode (Remote enabled only when
   configured), reviewer actor, and a pinned evaluation clock.

### Expected outcomes for bundled samples (evaluation clock 2026-12-28)

| Case | Documents | Identity | Risk | Recommendation | `EXCEPTION_ONLY` outcome |
| --- | --- | --- | --- | --- | --- |
| `sample-clean-approve` | PASS | PASS | PASS (LOW) | **APPROVE** | Auto-resolved, `APPROVE_CASE` committed by `AUTO_POLICY` |
| `sample-missing-documents` | FAIL | WARN | PASS | **REFER** | Escalated to human |
| `sample-identity-mismatch` | FAIL | FAIL | PASS | **REFER** | Escalated to human |
| `sample-medium-risk-refer` | PASS | PASS | WARN (MEDIUM) | **REFER** | Escalated to human |
| `sample-sanctions-hard-stop` | PASS | PASS | FAIL (HIGH, hard stop) | **REJECT** | Escalated to human |

Samples are anchored around December 2026. The app defaults to a pinned evaluation clock
(`2026-12-28T09:00:00Z`) so the 90-day proof-of-address freshness check stays reproducible;
disable it in Settings to evaluate against the device clock.

---

## 6. Database schema and synthetic data

Room database `onboarding_review.db` (schema exported to
`core/database/schemas/com.northcorp.casereviewer.core.database.OnboardingReviewDatabase/1.json`):

- `cases` — normalized case columns (customer, identity, address, employment, risk
  indicators) + `documentsJson` for the variable-length document list.
- `review_runs` — case FK, autonomy mode, status, recommendation decision/JSON, confidence,
  failure reason, timestamps.
- `agent_results` — one row per agent per run (unique `(runId, agent)`), status/verdict/
  confidence/output JSON/reasons/evidence/error/meta.
- `audit_events` — append-only workflow trace with JSON payloads, timestamped and indexed.
- `human_decisions` — reviewer actor, decision, reason, timestamp.
- `actions` — one per run (unique `runId`), proposed vs committed type, status, committedBy,
  unique idempotency key, timestamps.

Foreign keys cascade from `cases` → `review_runs` → agent results/events/decisions/actions.
`SampleCaseSeeder` loads `sample-data/*.json` from merged assets on first launch when the
cases table is empty, validates each case, and inserts it as `SAMPLE`. `ImportCaseUseCase`
and `CreateCaseUseCase` validate and insert `IMPORTED`/`MANUAL` cases (ID collision resolved
by generating a new id).

`sample-data/` itself is the seed source (single source of truth, also mounted as domain
test resources). Copy JSON cases via the import button (SAF picker) or create one in the
structured form.

---

## 7. Automated tests

`./gradlew :core:domain:test :core:network:testDebugUnitTest` — **40 tests**:

| Suite | Tests | Coverage |
| --- | --- | --- |
| `PolicyTest` | 9 | Verdict policy for all three specialist outputs; approve-only-when-all-clean; WARN/FAIL/degraded routing; hard-stop rejection; **policy guard overrides an unsafe model APPROVE draft**; safe fallback; name normalization |
| `OrchestratorTest` | 14 | Clean case auto-resolution via gateway; human approval parking + decision + override + duplicate rejection; all non-clean samples escalate with reasons; retries then `REFER`; transient failure succeeds on retry; malformed output retried/failed; hanging agent timeout; remote→mock degraded fallback; recommendation-agent safe fallback (`REFER` and hard-stop `REJECT`); policy guard end-to-end; simulated failure injection; step budget termination; unknown/non-synthetic case rejection |
| `ActionGatewayTest` | 4 | Auto commit only for clean APPROVE in `EXCEPTION_ONLY`; blocked cases audited; human commit only when run awaiting human; override recorded; idempotent proposal; duplicate/unknown action errors |
| `CaseUseCasesTest` | 5 | Import requires explicit `isSynthetic=true`; malformed/invalid JSON rejected; validation errors; id collision; create assigns id/source; all bundled samples are synthetic and valid |
| `AgentContractTest` | 3 | Invalid input rejected before LLM call; malformed/out-of-range/wrong-enum output becomes retryable `INVALID_OUTPUT`; recommendation agent applies policy guard end-to-end |
| `RemoteLlmClientTest` | 5 | Auth + correlation headers, OpenAI-compatible request/response mapping, code-fence stripping, no auth header without key, 5xx/429 retryable vs 4xx permanent, empty response handled |

Tests use a fixed evaluation clock `2026-12-28T09:00:00Z`, an in-memory repository
implementation mirroring the Room contract, scripted `LlmClient` fakes, virtual-time
coroutines (`StandardTestDispatcher`) and MockWebServer. No network access is required.

---

## 8. Assumptions

- All data is synthetic; `isSynthetic=true` is enforced on import, create, seed and at
  workflow start. No external identity, sanctions or OCR services are integrated.
- The deterministic mock provider is an acceptable AI implementation for this exercise; the
  same agent contracts work with the optional OpenAI-compatible adapter.
- Policy thresholds are illustrative: 90-day proof-of-address freshness; risk weights
  (sanctions 60, PEP 35, high-risk country 25, adverse media 20, prior rejections 10 each
  capped at 20, unemployed 10); bands LOW <25 ≤ MEDIUM <60 ≤ HIGH; approval confidence floor
  0.8; at most-retry/step/timeout defaults from `.env.example`.
- The "backend" runs on-device in `:core:domain` + Room; there is no server process. Android
  was agreed with HR as the delivery platform.
- A review run executes in the app process (on the application scope), not a durable job
  queue; 60-minute scope does not require background workers.
- Human decisions identify the reviewer by caller-supplied actor name/email only (no auth
  system in this demo).
- The remote provider is exercised by unit tests via MockWebServer, not by live calls (no
  key in CI/submission).

## 9. Completed functionality

- [x] Select, import (SAF JSON picker) or create (structured validated form) a synthetic case
- [x] Case data covers customer profile, identity, address, employment/company, supporting
      documents and basic risk indicators
- [x] Four specialised agents with explicit goals, typed inputs/outputs, validation and
      responsibilities, plus a registry
- [x] Supervisor/orchestrator owns the workflow, parallel phase, typed hand-offs,
      retries/timeouts/step budget and state machine
- [x] Typed, validated structured outputs passed between agents; policy guard
- [x] Final recommendation APPROVE / REJECT / REFER with rationale, confidence, per-agent
      basis and policy notes
- [x] Live execution trace, findings, evidence, raw typed outputs and append-only audit trail
      with export/share
- [x] Graceful failure handling: input validation, timeouts, retries, degraded provider
      fallback, failed agent results, recommendation fallback, gateway blocks
- [x] Two autonomy modes with distinct observable behaviour and explicit exception reasons
- [x] Recommendation separated from executable action; single ActionGateway with policy,
      authority and idempotency checks; human overrides flagged
- [x] Room relational schema + exported schema + first-launch seeding + settings DataStore
- [x] Retrofit/OkHttp remote LLM adapter with interceptors and BuildConfig configuration
- [x] Hilt DI, MVVM, clean multi-module architecture, type-safe Compose Navigation
- [x] 40 automated tests, synthetic sample data, `.env.example`, README
- [x] Milestone-based git history

## 10. Known limitations

- Mock provider is rule-based, not a real language model; the remote OpenAI-compatible
  adapter is implemented, unit-tested with MockWebServer and schema-validated, but not
  exercised against a live provider in the repo.
- On-device single-process Room DB; no multi-user sync, server-side queue or distributed
  workers. Runs launched in the app scope continue if the user navigates away, but process
  death interrupts an in-flight run (it is marked failed on next read only if it was mid-run;
  no recovery worker).
- No authentication/authorisation; reviewer `actor` is self-declared. No RBAC/4-eyes
  enforcement.
- Reviews are immutable snapshots; the same case can be reviewed repeatedly and each run
  is independent (no linkage to prior decisions beyond `priorRejections` in case data).
- No real OCR, sanctions screening, address verification or tamper-evident audit hashing.
- Sample cases are anchored around December 2026; the pinned evaluation clock keeps
  deterministic results, otherwise the device date applies.
- In-memory UI state is lost on process death (persisted data reloads from Room).
- Rate limiting, request-body redaction beyond BASIC logging, and certificate pinning are
  not implemented in this demo.

## 11. Security considerations

- Synthetic-only guardrail: explicit `isSynthetic=true` enforced at every boundary; sample
  data uses reserved fictional identifiers only.
- Every case and every agent input/output is type- and range-validated; malformed model
  output is rejected and retried, never trusted.
- No secrets in the repo; `local.properties`/`.env` git-ignored; `.env.example` contains
  placeholders only. API keys live in `BuildConfig` at build time, are never logged or shown
  in UI, and are sent only as an `Authorization: Bearer` header over HTTPS
  (`usesCleartextTraffic=false`).
- OkHttp logging is BASIC-only in debug builds (method/URL/status), never headers or
  bodies; keys and synthetic payloads are not logged.
- Action execution is gated: agents cannot write actions; gateway checks state, mode,
  authority and idempotency; all blocks/commits audited.
- Safety-by-default: failed/missing agent output can only reduce autonomy (`REFER` +
  human action), never auto-approve.
- Append-only audit events and separate `human_decisions` support after-the-fact review.
- No file paths are executed; imported JSON is parsed into typed models and validated.
- Productionisation would move LLM calls behind a backend proxy so keys never ship in the
  client and PII redaction can happen before any external call.

## 12. How the solution would be productionised

- **Backend boundary**: keep `:core:domain` as the shared business core; add a server
  (Ktor/Spring) that owns provider keys, durable runs, auth and audit storage. The Android
  app would call that API (Retrofit already in place) rather than an LLM directly.
- **Database**: Room → PostgreSQL with migrations; append-only audit/events in a write-once
  store (WORM/object storage or append-only DB role); retention policies and backups.
- **Asynchronous processing**: API returns 202 + run id; durable queue (SQS/SNS, BullMQ,
  Temporal) drives the orchestrator; workers scale horizontally; idempotent run creation;
  SSE/WebSocket run progress to the app (replace Room Flow observation).
- **LLM providers**: keep the adapter; add provider timeouts/rate limiting, cost/token
  accounting, per-agent model selection, prompt/version pinning, deterministic fallback.
  Schema-validate every output; keep deterministic policy guards after AI output.
- **Security**: OIDC/SSO authentication, RBAC (reviewer, senior reviewer, admin), 4-eyes
  approval for high-risk overrides, signed/time-limited decision tokens, Play Integrity/
  device attestation, certificate pinning, secrets manager/KMS, PII redaction before
  external LLM calls, tamper-evident audit hashing.
- **Operations**: structured logging with trace/run IDs, OpenTelemetry traces and metrics
  (agent latency/error/retry rates, auto-resolution rate, override rate, exception reasons),
  dashboards/alerts, health/readiness probes, containerisation (Docker/Helm), CI running
  `assembleDebug`, unit tests, lint/type checks, dependency and secret scanning.
- **Data/eval**: synthetic data generator for load tests, evaluation datasets for agent and
  policy regression tests, versioned policy configuration behind feature flags, shadow-mode
  evaluation before expanding autonomy.

## 13. How autonomy could be increased safely over time

1. **Shadow mode**: auto-recommendations are computed but never committed; compare them
   against human decisions and track agreement/override reasons.
2. **Segment-based rollout**: enable `EXCEPTION_ONLY` first for low-risk, clean cases and a
   small percentage of runs; expand by risk band/case type using feature flags.
3. **Confidence calibration**: measure calibration of agent confidence against human
   overrides; raise `MIN_APPROVE_CONFIDENCE` only with evidence. Add per-agent reliability
   metrics and automatic escalation on drift.
4. **Policy-as-code**: version deterministic rules and guards; every policy change goes
   through review and regression tests/eval datasets before deployment.
5. **Reversible actions**: in production, actions (e.g. account opening) should be
   staged/saga-based with a review window and compensation path so automation can be
   reversed if a post-hoc check fails.
6. **Expanded scope only after quality gates**: add more document/risk checks and higher-
   risk segments only when shadow-mode precision/recall and audit sampling targets are met.
7. **Kill switch and circuit breaker**: immediate global/per-segment fallback to
   `HUMAN_APPROVAL`, plus automatic fallback on elevated error/retry/override rates.
8. **Human-in-the-loop for policy changes**: any change to auto-commit criteria requires
   senior reviewer sign-off, staged rollout and monitoring.

## 14. AI tool usage disclosure

This implementation was produced in an AI-assisted engineering session using **opencode
(AI coding agent, model `deepseek-v4.1-flash`)** under the candidate's direction. The AI
assistant generated the implementation, tests and documentation from the candidate's
requirements and constraints.

**Decisions directed and owned by the candidate:**

- Agreed with HR to deliver the assignment as an Android application instead of the
  original React + Node.js + TypeScript stack.
- Selected the technology stack: Kotlin, Jetpack Compose, Hilt (Dagger), Retrofit + OkHttp
  interceptors, Room (SQLite), DataStore, MVVM and Clean Architecture.
- Specified the product requirements: synthetic-only cases, four specialised agents,
  typed contracts, supervisor orchestration, two autonomy modes, failure/retry handling,
  auditability, policy guard, ActionGateway separation, fault injection, automated tests
  and a milestone commit history.
- Directed the end-to-end delivery, ran/checked the app on an emulator, and owns final
  review and defence of the submission.

**AI-assisted implementation decisions:** module boundaries, the orchestrator state
machine's detailed mechanics (retry/timeout/step-budget implementation), Room schema and
mappers, Compose screen composition, illustrative policy weights/thresholds, test-suite
design and documentation drafting. These are AI-proposed, candidate-approved decisions;
the candidate remains responsible for reviewing and defending them in the interview.

**AI tool used:** opencode CLI AI coding agent (`deepseek-v4.1-flash`). No live LLM
provider key is required for the bundled deterministic mock or the automated tests; the
optional remote provider is configured through git-ignored `.env` / `local.properties`.

---

## 15. Commit history

The repository history is Android-only: the earlier web prototype was dropped from
history before submission. Milestones: scaffold/tooling → core typed model → agents +
policy → orchestrator + gateway + use cases → Room/DataStore → network adapter → design
system → feature screens → app wiring → domain tests → network tests → documentation →
build configuration. Run `git log --oneline` to inspect.
