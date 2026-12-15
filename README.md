<<<<<<< HEAD
# OwlInsight_Java_Language_Service

Finds the syntax errors in a user's Java code, explains them and proposes corrections the user can
preview, apply or reject.

- **Detection is deterministic.** The JDK's own compiler (`javax.tools`, parse phase only) reports the syntax
  errors for the Java release the user picked (`javac --release N`). That includes constructs the release
  doesn't support, such as a `record` on Java 8. The model never decides *whether* something is an error.
- **Explanations and fixes are RAG-grounded.** A local Ollama model (the same models as the English
  service) explains each error and proposes the smallest fix. It's grounded in the
  **Java Language Specification (SE 21)** and the official **dev.java Learn** tutorials, which are
  ingested into a MongoDB Atlas vector store.
- **Rich domain model.** `JavaAnalysisRequest` (the aggregate root) owns its `JavaDiagnostic`s and their
  `CorrectionSuggestion`s and enforces the rules: the status lifecycle, that suggestions never conflict,
  and that decisions are only allowed on a completed analysis. Services only coordinate.

Port **8082**. Reached through the API gateway at `/api/java-analyses/**`. The gateway sets `X-User-Id`
from the JWT.

## Flow

```
Client ── POST /api/java-analyses ─────────────► 202 QUEUED  (stored, queued for a worker)
          GET  /api/java-analyses/{id}  (poll) ─► PROCESSING … COMPLETED | FAILED
          PATCH …/suggestions/{sid} {ACCEPTED|REJECTED|PENDING} ─► correctedCode updated
          POST …/{id}/rerun  (only FAILED) ─────► 202 QUEUED
```

The worker runs: javac parse → (no errors: done, the model isn't called) → retrieve documentation per
error → one model call explains every error → each fix is located in the code → javac checks the code
with all fixes applied → COMPLETED.

The result of that last check is `correctionCheck`:

| Value | Meaning |
|---|---|
| `PASSED` | With every suggestion applied, the code has no syntax errors |
| `ERRORS_REMAIN` | Syntax errors are left: a fix is wrong or missing, or fixing one error revealed another |
| `null` | Nothing was suggested, the check could not run, or the analysis is older than the check |

It describes all suggestions together, so accepting only some of them can still leave errors. It covers syntax
only, not whether the code does what the user meant.

If the model or the vector store fails, the request becomes FAILED with a message, and the user re-runs it.
Requests interrupted by a restart are marked FAILED on startup.

## API

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/java-analyses/java-versions` | Releases for the language-profile selector (filtered to the running JDK) |
| POST | `/api/java-analyses` | `{sourceCode, javaVersion?, buildSystem?, analysisId?, inputVersionId?}` → 202 |
| GET | `/api/java-analyses?limit=20` | The user's recent analyses |
| GET | `/api/java-analyses/{requestId}` | Status, diagnostics with suggestions, `correctedCode`, `correctionCheck` |
| PATCH | `/api/java-analyses/{requestId}/suggestions/{suggestionId}` | `{userAction}`; 409 if not COMPLETED |
| POST | `/api/java-analyses/{requestId}/rerun` | Re-run a FAILED analysis; 409 otherwise |

Errors are RFC 7807 problem details. Swagger UI: `http://localhost:8082/swagger-ui.html`.

## Data model (MongoDB, database `java_analysis`)

The designed relational tables became collections. Field names are kept as designed (snake_case).

| Collection | Fields | Changes vs. the design |
|---|---|---|
| `java_analysis_request` | `_id` (request_id), analysis_id, input_version_id, java_version, build_system, status, created_at, completed_at | **+ user_id** (ownership: users only see their own), **+ source_code** (needed to re-run and to apply fixes), **+ failure_reason** (shown with the re-run option), **+ correction_check** (whether the suggested fixes work) |
| `java_diagnostic` | `_id` (diagnostic_id), request_id, code, category, severity, message, start_offset, end_offset, line_number, column_number, raw_output | `raw_output` (JSONB) is an embedded document holding javac's report |
| `java_suggestion` *(new)* | `_id` (suggestion_id), diagnostic_id (unique), request_id, start_offset, end_offset, original_text, suggested_text, explanation, references[], user_action, created_at, decided_at | Holds the correction and the user's decision, kept apart so compiler output stays exactly as reported |
| `audit_event` *(new)* | `_id` (event_id), event_type, user_id, analysis_id (the request_id), suggestion_id, old_value, new_value, detail, model, prompt_version, occurred_at | Insert-only log of submissions, completions, failures, re-runs and every decision, written in the same transaction as the change. Same fields as in the English service |
| `java_documents` | embedding, text, metadata {source, title, url, page} | RAG vector store (Atlas vector index `java_vector_index`) |
| `rag_ingestions` | `_id` (page url), sha256, segments, ingestedAt | Makes ingestion idempotent per page |

`analysis_id` and `input_version_id` are optional links to the Analysis service, which doesn't send them yet.
`category` values: SYNTAX, LANGUAGE_LEVEL (feature not in the chosen release), and TYPE / SCOPE / API / OTHER
reserved for future analyses. Accepted corrections are never written into `source_code`: `correctedCode` is
computed, so rejecting or undoing a decision always gives the original code back.

## Running locally

Needs a **JDK 21** (not a JRE: the service runs javac), a MongoDB **Atlas** cluster (vector search) and Ollama.

```bash
cp .env.example .env          # set MONGODB_URI (the English service's cluster works: data goes to its own database)
ollama pull qwen3-embedding:4b && ollama pull qwen3.5:latest
RAG_INGEST_ON_STARTUP=true ./mvnw spring-boot:run   # first run: downloads and embeds the documentation
./mvnw spring-boot:run                              # later runs
```

The first ingestion downloads about 36 pages (cached in `.rag-cache/`) and embeds them. That takes a while
on a local model. Unchanged pages are skipped on later runs. To pick up new versions of the docs, delete
`.rag-cache/`. The page list is `rag.sources` in `application.yml`.

`rag.retrieval.min-score` (0.75) is a starting value. Calibrate it on the ingested corpus the way the English
service was calibrated: log a few real queries and set it between the scores of relevant and unrelated excerpts.

Docker: `docker compose up --build` (put the Atlas URI in `secrets`).

## Tests

```bash
./mvnw test                       # unit tests: domain rules, real javac, services, controller, HTML extraction
./mvnw test -Pintegration-tests   # also the MongoDB store round-trip (Testcontainers, needs Docker)
```

## Definition of Done: where each item is covered

| DoD item | How |
|---|---|
| Results presented; errors with suggestions; affected fragments identified | `GET /{id}`: diagnostics with line, column, offsets and suggestion; the client shows the affected line |
| Explanation of the issue and the correction | `suggestion.explanation` + documentation `references` (JLS section links) |
| Preview before applying | Client "Preview" shows the line before and after; offsets let any client build a preview |
| Approve / reject; approved applied; rejected changes nothing | `PATCH` decisions; `correctedCode` applies only ACCEPTED suggestions (`JavaAnalysisRequestTest`) |
| Language profile selection | Java release selector (`/java-versions`), checked with `javac --release N` |
| Failures show an error and offer a re-run | Status FAILED + `failureReason`; `POST /{id}/rerun`; client "Re-run analysis" |
| Continue with subsequent analysis | "Use in editor" moves the corrected code back for a new analysis; recent-analysis list |
=======
# OwlInsight_Java_Language_Analysis_Service
>>>>>>> 24c3cfcc8c25cce7454608d38e00f8231de0fa84
