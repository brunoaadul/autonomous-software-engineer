# Autonomous AI Engineer

Spring Boot backend starter for the Autonomous Software Engineer project.

## Requirements

- JDK 25 LTS
- Maven 3.9+
- PostgreSQL

## Configure and run

Create a PostgreSQL database named `ase` and configure these environment
variables as needed:

| Variable | Purpose | Default |
| --- | --- | --- |
| `DATABASE_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/ase` |
| `DB_USERNAME` | Database user | `ase` |
| `DB_PASSWORD` | Database password | empty |
| `STRIPE_SECRET_KEY` | Stripe secret API key | unset |
| `STRIPE_WEBHOOK_SECRET` | Stripe webhook signing secret | unset |
| `BILLING_SUCCESS_URL` | Checkout success redirect URL | `http://localhost:8080/?billing=success` |
| `BILLING_CANCEL_URL` | Checkout cancel redirect URL | `http://localhost:8080/?billing=cancel` |
| `AI_PROVIDER` | Task analysis provider (`admin`, `offline`, or `ollama`) | `admin` |
| `APP_ADMIN_EMAILS` | Comma-separated allowlist of administrator email addresses | unset |
| `APP_ADMIN_ENCRYPTION_KEY` | Base64-encoded 32-byte key used to encrypt provider credentials | unset |
| `OLLAMA_BASE_URL` | Loopback Ollama URL (only used when provider is `ollama`) | `http://localhost:11434` |
| `OLLAMA_MODEL` | Locally installed Ollama model | `qwen2.5-coder:7b` |

Database schema changes are applied by Flyway at startup. Keep Stripe keys in
environment-specific secret storage; never commit them.
Configure `APP_ADMIN_EMAILS` with at least one trusted address before
registering that account. Generate `APP_ADMIN_ENCRYPTION_KEY` with a secure
random 32-byte key, Base64-encode it, and keep it stable in secret storage:
changing it makes previously saved provider credentials undecryptable. Never
commit the key or provider API keys.

```shell
mvn spring-boot:run
```

The service starts on `http://localhost:8080`. Check that it is responding:

```shell
curl http://localhost:8080/api/v1/health
```

## Web console

The production-minded web console is served from the Spring origin at
`http://localhost:8080/`. It uses the same `/api/v1/auth` and
`/api/v1/billing` endpoints and stores the bearer token only in
`sessionStorage`; it does not use local storage. Static assets are served from
`src/main/resources/static/`, with no separate frontend build.

The UI distinguishes API health from product readiness. It supports creating
and listing projects and submitting requests for review after payment-method
setup. Request planning and project memory are available through the API. The
product does not generate or autonomously execute code; approved tasks can run
project tests through the isolated test-run feature described below. Stripe
Checkout setup does not charge or hold funds and does not enable recurring
billing. The default setup return URLs point back to `http://localhost:8080/`; override
`BILLING_SUCCESS_URL` and `BILLING_CANCEL_URL` when deploying behind a different
public origin.

## Accounts and access

- `POST /api/v1/auth/register` creates an account and returns an access token.
- `POST /api/v1/auth/login` authenticates and returns an access token.
- `GET /api/v1/auth/me` returns the current account and its payment-method state.
- `POST /api/v1/auth/logout` revokes the current token.
- Send the token as `Authorization: Bearer <token>`. Tokens expire after 24
  hours and only their SHA-256 hashes are stored.
- Passwords must be at least 12 characters; BCrypt hashes are stored.

New accounts receive 30 days of access without a payment method. After the
trial, a payment method confirmed by Stripe is required for application
features. Allowlisted administrators can access the admin API without a
payment method.

## Administration and LLM providers

After an allowlisted administrator signs in, the web console exposes the
administration panel. It can configure OpenAI, Anthropic, Google Gemini, Azure
OpenAI, OpenAI-compatible endpoints, and local Ollama; inspect the latest 100
accounts and projects; and enable or disable user accounts. Disabling an
account revokes its active sessions. Provider API keys are encrypted at rest
with `APP_ADMIN_ENCRYPTION_KEY` and are write-only: the API never returns them.
The provider test action sends a minimal test prompt to that provider.

`AI_PROVIDER=admin` routes model requests through the currently active provider
configured in the panel. `AI_PROVIDER=offline` disables dashboard-managed
provider routing, while `AI_PROVIDER=ollama` uses the standalone Ollama
configuration above.

## Projects

- `POST /api/v1/projects` creates a project with `name`, `description`, and
  `objective`.
- `GET /api/v1/projects` lists the authenticated user's projects, newest first.
- Project names are limited to 120 characters, descriptions to 5,000, and
  objectives to 2,000. All fields are required.
- Projects are persisted in PostgreSQL and scoped to their owner; one account
  cannot list another account's projects.
- The web console includes the project form and list. Creating projects does
  not yet trigger autonomous engineering work.

## Engineering requests

- `POST /api/v1/projects/{projectId}/tasks` saves a natural-language request
  under an owned project with `{"description":"..."}`.
- `GET /api/v1/projects/{projectId}/tasks` lists that project's requests,
  newest first. Requests for projects owned by another account return `404`.
- Request descriptions are required and limited to 10,000 characters.
- New requests have `SUBMITTED` status. Saving one creates an initial
  interpretation, clarification questions, acceptance criteria, assumptions,
  potential conflicts, and proposed implementation steps without starting code
  changes or execution.
- Each task response includes `implementationTasks`, a structured version of
  the plan with 1-based per-plan IDs, `HIGH`/`MEDIUM`/`LOW` priorities, and
  dependency IDs. Independent preparation steps can share a prerequisite;
  implementation follows all preparation steps, and verification follows
  implementation. Priorities reflect task importance and verification work
  stays within the approved plan; this does not execute the tasks.
- Task analysis uses a deterministic offline implementation by default. To use
  a locally running Ollama service, set `AI_PROVIDER=ollama` and configure
  `OLLAMA_BASE_URL` and `OLLAMA_MODEL`. Only loopback HTTP URLs are accepted;
  task and project text is not sent to a third-party model service. Ollama
  failures are surfaced rather than silently replaced with a deterministic
  response.
- `PUT /api/v1/projects/{projectId}/tasks/{taskId}/review` approves or rejects
  a submitted task plan. Approvals mark the task `APPROVED`; rejections mark it
  `REJECTED` and require a reason. Repeated reviews are rejected.
- `PUT /api/v1/projects/{projectId}/tasks/{taskId}/clarifications` saves an
  ordered `answers` array for the generated clarification questions. The
  answers update the task interpretation and plan; every question must be
  answered before approval. Answers can be revised until the task is reviewed.
- `PUT /api/v1/projects/{projectId}/tasks/{taskId}/status` advances an approved
  task through `IN_PROGRESS`, `BLOCKED`, and `COMPLETED`. Blocking requires a
  reason; only valid lifecycle transitions are accepted.
- `GET /api/v1/projects/{projectId}/tasks/{taskId}/history` returns the
  timestamped submission, review, and progress transitions. These actions
  update workflow state only; they do not execute code.
- `GET /api/v1/projects/{projectId}/progress` reports owner-scoped task totals
  by status and the percentage completed (`completed / total`, rounded to the
  nearest whole percent; empty projects report 0%).

## Persistent project memory

- `GET /api/v1/projects/{projectId}/memory` lists saved project notes, newest
  first.
- `POST /api/v1/projects/{projectId}/memory` creates a note with a `title`
  (maximum 120 characters) and `content` (maximum 4,000 characters).
- `PUT /api/v1/projects/{projectId}/memory/{entryId}` updates a note, and
  `DELETE` on the same path removes it.
- Memory is scoped to the owning project and included as context in future
  task analysis. The offline analyzer incorporates a bounded excerpt; Ollama
  receives the bounded saved context as part of the local analysis request.

## Codebase inspection

- `PUT /api/v1/projects/{projectId}/codebase` imports a public HTTPS Git
  repository and performs a read-only structural inspection.
- `GET /api/v1/projects/{projectId}/codebase` returns the saved repository URL,
  revision, summary, and inspection time.
- Inspection detects languages and common build tools, counts source files,
  and summarizes top-level directories. Successful clones are retained in an
  isolated project workspace for subsequent file operations.

## Project workspace files

Successful repository imports are retained in an isolated workspace for the
project. Account owners can:

- `GET /api/v1/projects/{projectId}/codebase/files?path=<relative-path>` read a
  UTF-8 project file.
- `PUT /api/v1/projects/{projectId}/codebase/files` create or modify a project
  file with `{"path":"src/example.txt","content":"..."}`.
- `DELETE /api/v1/projects/{projectId}/codebase/files?path=<relative-path>`
  delete a project file.
- `POST /api/v1/projects/{projectId}/codebase/files/proposals` create a proposed
  file change.
- `PUT /api/v1/projects/{projectId}/codebase/files/proposals/{changeId}/apply`
  apply a proposed change.
- `PUT /api/v1/projects/{projectId}/codebase/files/proposals/{changeId}/reject`
  reject a proposed change with `{"reason":"..."}`.
- `GET /api/v1/projects/{projectId}/codebase/files/history` list file-change
  history.

Workspace operations are project-owner scoped and reject absolute paths,
parent traversal, and `.git` internals. File changes are recorded in
PostgreSQL. The application does not implement general engineering requests
autonomously; test-driven fixes that pass isolated verification are the
exception described below.

## Git and pull-request workflow

The authenticated, project-owner-scoped version-control API is rooted at
`/api/v1/projects/{projectId}/version-control`. It supports repository
initialization, status and branch listing, development-branch creation,
working/staged diffs, commit history, deterministic commit-message suggestions,
selected-file commits, push/pull to `origin`, conflict listing and explicit
file-content resolution, and restore of tracked files from a selected commit
(or `HEAD`). Commit and restore requests name exact relative file paths;
credential files, `.git` internals, traversal, and symbolic links are rejected.
Restores require an explicit discard confirmation.

Pull requests use the server account's existing `gh` authentication:
`GET /pull-requests?state=open` lists requests and `POST /pull-requests` opens
one for the current development branch. `GET /pull-requests/{number}/review`
returns the current diff and a short-lived review token. Merging requires that
token and rechecks the diff and head revision, so a changed pull request must
be reviewed again. Merge methods are `merge`, `squash`, and `rebase`.

Install Git for local version-control operations and GitHub CLI (`gh`) for
pull-request operations. Authenticate `gh` as the operating-system account
running the application (`gh auth login`). This deployment uses that
server-local identity rather than storing per-user Git credentials; in a
multi-user deployment, remote operations therefore share that configured
identity. The application removes credential-like environment variables,
disables interactive prompts, does not persist Git credentials, and redacts
credentials embedded in remote URLs from command output. Pulling requires a
clean worktree and an upstream branch; merge conflicts are reported and must
be resolved explicitly before committing the merge.

## Terminal command execution

Approved or active engineering tasks can start allowlisted commands in the
project workspace:

- `POST /api/v1/projects/{projectId}/tasks/{taskId}/commands`
- `GET /api/v1/projects/{projectId}/tasks/{taskId}/commands`
- `GET /api/v1/projects/{projectId}/tasks/{taskId}/commands/{executionId}`
- `PUT /api/v1/projects/{projectId}/tasks/{taskId}/commands/{executionId}/cancel`

The start request uses `{"executable":"java","arguments":["-version"],"timeoutSeconds":30}`.
Supported executables are `java`, `git`, `mvn`, `npm`, and `gradle`. The service
allows only known build/read operations, rejects shell metacharacters, removes
credential-like environment variables, restricts execution to the project
workspace, applies a one-to-five-minute timeout, truncates large output, and
persists command status, exit code, stdout, stderr, and timestamps.

## Project test execution

Approved or active tasks can run project tests with these task-scoped endpoints:

- `POST /api/v1/projects/{projectId}/tasks/{taskId}/test-runs`
- `GET /api/v1/projects/{projectId}/tasks/{taskId}/test-runs`
- `GET /api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}`
- `PUT /api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}/cancel`

The start request accepts `framework` (`MAVEN`, `GRADLE`, or `NPM`),
`workingDirectory` (relative to the project root, default `.`), and
`timeoutSeconds` (1–300). Tests run in Docker with no network, a read-only
container filesystem, dropped Linux capabilities, and CPU, memory, and process
limits. The runner uses fixed test commands and pre-pulled images; configure a
working Docker engine and pull the default images before use:

```shell
docker pull maven:3.9.11-eclipse-temurin-25
docker pull gradle:9.2.1-jdk25
docker pull node:24.11.1-bookworm
```

The Docker executable and image tags can be overridden with `DOCKER_EXECUTABLE`,
`MAVEN_TEST_IMAGE`, `GRADLE_TEST_IMAGE`, and `NPM_TEST_IMAGE`. The cache paths
and disposable workspace root can be set with `MAVEN_TEST_CACHE`,
`GRADLE_TEST_CACHE`, and `ASE_TEST_SANDBOX_ROOT`.

Maven and Gradle use the configured local dependency caches in offline mode;
npm requires its dependencies to be present in the project workspace. Each run
uses a disposable workspace copy that excludes Git metadata and common
credential files. The API persists the run status, bounded process output,
timestamps, and counts from supported `TEST-*.xml` reports. npm runs without
such a report still include their process output, but report counts are
unavailable. The runner does not generate tests.

### Test failure diagnosis and repair

Failed or errored test runs can start a repair attempt with:

- `POST /api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}/repairs`
- `GET /api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}/repairs`

Configure `AI_PROVIDER=ollama` to enable repair generation. The application
sends bounded test output and selected source files only to the configured
loopback Ollama service. In offline mode, it records a deterministic failure
summary and reports that automatic repair is unavailable; it does not invent a
fix.

Generated changes are restricted to source files under `src/` (not tests,
dependency manifests, or configuration), capped in size, and tested in a
separate Docker copy with the same network and resource restrictions. A change
is written to the project workspace only if the isolated rerun exits
successfully and the original source has not changed since verification.
Applied changes are recorded in project file history. Failed verification
leaves the project unchanged; repair status, diagnosis, attempted fix summary,
and verification output are retained. Identical unsuccessful fixes are not
retried automatically, and unresolved cases are surfaced for human review.

## Payment-method setup

`POST /api/v1/billing/setup-session` (authenticated) returns a Stripe Checkout
URL in `checkoutUrl`. Checkout uses Stripe's **setup** mode and accepts cards;
card details are entered directly with Stripe and are not stored by this
application. After setup, Stripe must send a signed
`checkout.session.completed` event to `POST /api/v1/billing/webhook` before the
account is marked as having a saved method. Configure that endpoint in Stripe
and set `STRIPE_WEBHOOK_SECRET`.

This version does **not** charge or place a hold on a card, create a paid
subscription, or automatically bill users. No price or billing interval has
been defined, and recurring charges must not be enabled without explicit,
informed user consent. M-PESA and UPI are not integrated. Stripe card support
depends on the merchant account's country and Stripe availability.

## Test

Tests use an in-memory H2 database and do not call Stripe:

```shell
mvn test
```

## Project layout

```text
src/
  main/
    java/com/ase/
      api/             HTTP controllers and request/response types
      application/     Use cases and orchestration
      domain/          Core models and business rules
      infrastructure/  External integrations and persistence adapters
    resources/         Application configuration
  test/
    java/com/ase/      Automated tests
```

The backend provides health, account registration/login, bearer sessions,
payment-method setup and gating, per-account projects and persistent project
memory, read-only codebase import/inspection, project-scoped request analysis,
structured proposed plans, human review, task status/history, and progress
summaries. It does not write or execute code in imported repositories.
