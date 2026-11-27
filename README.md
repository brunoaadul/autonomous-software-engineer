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

Database schema changes are applied by Flyway at startup. Keep Stripe keys in
environment-specific secret storage; never commit them.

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
and listing projects and saving natural-language requests after payment-method
setup; planning and execution are not implemented yet. Stripe Checkout setup
does not charge or hold funds and does not enable recurring billing. The
default setup return URLs point back to `http://localhost:8080/`; override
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

The health endpoint, registration, login, and billing setup/webhook routes are
available without a saved payment method. Other `/api/v1/` routes require a
valid bearer token and a payment method confirmed by Stripe.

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
  interpretation, clarification questions, and proposed implementation steps
  without starting code changes or execution.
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

## Codebase inspection

- `PUT /api/v1/projects/{projectId}/codebase` imports a public HTTPS Git
  repository and performs a read-only structural inspection.
- `GET /api/v1/projects/{projectId}/codebase` returns the saved repository URL,
  revision, summary, and inspection time.
- Inspection detects languages and common build tools, counts source files,
  and summarizes top-level directories. The clone is temporary and is removed
  after inspection.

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

The backend currently provides health, account registration/login, bearer
sessions, payment-method setup and gating, per-account project creation and
listing, and project-scoped request intake. Project analysis, task
execution, repository import, and other workflows in the requirements
document have not yet been implemented. Submitted requests receive a
deterministic initial interpretation and proposed implementation plan.
