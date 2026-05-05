# INTERNAL — Backend tasks: tips to avoid common pitfalls




---

## Java track

### Read API *(mid)*

**Traps in the request:**

1. **No max page size enforced.** The wording says "default 20, max your
   call". A weak candidate accepts `?size=1000000` and OOMs the JVM. A strong
   candidate caps at e.g. 100 with a 400 on overflow.

2. **Date filters and timezones.** `from` / `to` in ISO-8601. If the
   candidate doesn't normalize to UTC server-side, results vary depending on
   the client's tz offset. Spring Boot's `LocalDateTime` parsing is a
   particular trap — it ignores the offset silently. Want: `Instant` or
   `OffsetDateTime`.

3. **N+1 / SELECT \***. The naive `findAll()` loads the whole table; a strong
   candidate uses `Specification`/`Criteria`/native query with WHERE pushdown
   and pagination at the DB level (`Pageable`).

4. **Payload re-parsing.** Spec says "include the original payload as JSON".
   Trap: candidate stores TEXT and serializes it back as a JSON string
   (`"{\"foo\":\"bar\"}"` instead of `{"foo":"bar"}`). Want: parse on the way
   out, or change the column type to `jsonb` (bonus).

5. **404 vs 500.** Trap: `repository.findById(id).get()` throws on missing,
   returning 500. Want: `Optional` handling with proper 404.

6. **Index on `created_at`.** Already in `init.sql`, but if candidate adds
   filter on `type`, they need either an index or to document why not.

### Statistics *(mid)*

**Traps:**

1. **`type` is inside `payload` TEXT.** The current schema has
   `payload TEXT NOT NULL` and no `type` column. Naive solution: load all
   rows, parse JSON in Java, count. Won't survive 1M rows. Want:
   - Migrate to `payload JSONB`, query
     `payload->>'type'` with an index, OR
   - Materialize `type` into a separate column at insert time, OR
   - Maintain a counter table updated on insert.
     All three are acceptable; the README should justify the choice.

2. **"Last 24h" / "Last 7 days".** Same timezone trap as the Read API. Use
   server UTC, not local time.

3. **Caching.** Strong candidates add caching with a sensible TTL (Spring
   Cache, Caffeine). Mid candidates may not — note it.

4. **Connection pool exhaustion.** If they hold a slow query open without
   `@Transactional(readOnly = true)` and proper pool sizing, the endpoint
   will starve writes. Subtle, but worth checking under load.

### Authentication *(senior)*

**Traps:**

1. **JWT secret in `application.properties`.** Naive: `jwt.secret=mysecret`
   committed to repo. Want: env var, with a startup check that the value is
   set and long enough.

2. **Algorithm confusion.** If they use `io.jsonwebtoken` and accept
   `alg=none` or allow both HS256 and RS256, they have a CVE. Look for an
   explicit allow-list of algorithms.

3. **Token TTL.** Trap: 1 year TTL with no refresh mechanism. Want: short
   access token (≤1h) + refresh token, OR documented decision.

4. **Role enforcement.** Trap: roles are present in the token but the
   `DELETE /events/{id}` endpoint doesn't actually check role. Use
   `@PreAuthorize("hasRole('ADMIN')")` or equivalent.

5. **Password storage.** Even though the spec says "seeded from config", if
   they store plain-text in `application.properties`, that's a fail. Want:
   BCrypt-hashed passwords in config, or external user store with hashes.

6. **Open `POST /events`.** Spec explicitly leaves this open and asks the
   candidate to flag it. A senior must mention it; a senior who *doesn't*
   mention it is a downgrade.

7. **CORS.** Either silently `*` or completely missing. Both are wrong for
   an authenticated API; want explicit allow-list.

8. **Constant-time comparisons** for secrets/tokens. Bonus.

---

## Python track

### Control plane: health & status *(mid)*

**Traps:**

1. **The killer trap: idempotency.** The supplied code uses
   `uuid.uuid4().xml` as the Minio object key, which is a random value with
   no link to the event id. The candidate must realize that
   `GET /events/{id}/status` is **impossible** to answer reliably without
   fixing this — they need to either:
   - Derive the object key deterministically from `event_id` (e.g.,
     `{event_id}.xml`) — best, also fixes idempotency for free, OR
   - Maintain a separate index (DB table, in-memory map persisted to disk,
     etc.) mapping `event_id` → `object_key`.

   The first option is what we want. If they go with the second without
   noticing the idempotency angle, that's a partial pass.

2. **"Real" health check.** Naive: return `200 OK` always. Want: actually
   reach Kafka (e.g. list topics, ping the consumer's assignment) and Minio
   (e.g. `bucket_exists`). And — subtle — health checks shouldn't perform
   expensive ops on every probe.

3. **Threading vs the consumer loop.** FastAPI/Flask servers run in a thread
   pool; `confluent_kafka.Consumer` is not thread-safe. The candidate has to
   either run the consumer on a dedicated thread/process and pass status via
   a shared structure, or use an async-native Kafka client (`aiokafka`).
   Look for awareness of this — many candidates will write code that
   "works" but races.

4. **Persisting status across restarts.** In-memory dict = lost on restart.
   Multiple replicas = inconsistent. Strong candidates put the index in the
   existing Postgres or in a Minio metadata field. Mid candidates may
   in-memory it and document the limitation — acceptable.

### Replay *(mid)*

**Traps:**

1. **No idempotency.** If the original "fix" in Health & status was the
   deterministic filename approach, replay naturally overwrites the same
   object — clean. If the candidate skipped the idempotency angle there,
   replay will create a second Minio object. Catch this in review.

2. **Synchronous re-fetch with no timeout.** `requests.get(java_api_url)`
   with default infinite timeout. A slow `event-api` blocks the whole
   replay endpoint. Want: timeout + retry + fail-fast.

3. **Re-publishing without preserving the key.** If the original event was
   keyed by event id and the candidate re-publishes with a fresh key (or no
   key), partition assignment changes — breaks ordering guarantees.

4. **Re-fetching from Postgres directly.** Allowed by the spec, but a
   senior should flag the coupling concern — two services writing to / reading
   from the same table is a smell.

5. **Returning `200` instead of `202`.** Spec says `202 Accepted` because the
   work is async. Worth noting if missed.

### Concurrent processing with ordering & graceful shutdown *(senior)*

**Traps:**

1. **Naive thread pool ignores key ordering.** If they use
   `concurrent.futures.ThreadPoolExecutor` and submit each message
   independently, ordering is lost. Want: per-key worker assignment
   (hash key → worker), OR per-partition worker (Kafka already partitions
   by key, so one worker per partition preserves ordering naturally).

2. **Out-of-order offset commits.** With concurrent processing, message
   N+1 may finish before message N. If they commit eagerly, a crash between
   N+1 commit and N completion loses N. Want: commit only the highest
   contiguous completed offset, or use Kafka transactions.

3. **Unbounded queue / no backpressure.** `asyncio.Queue()` without
   `maxsize` or a semaphore wrapping submission — memory bomb if Minio
   slows. Want: bounded queue that pauses Kafka polling when full.

4. **Graceful shutdown.** Two failure modes:
   - Doesn't install signal handlers at all (just gets killed).
   - Installs handlers but doesn't wait for in-flight work — partial commits.
     Want: drain in-flight tasks, commit final offsets, then exit.

5. **GIL-bound vs IO-bound confusion.** This workload is IO-bound (Kafka +
   Minio), so threads or asyncio are fine. A candidate using
   `multiprocessing` is over-engineering and will hit serialization issues.
   Note in review.

6. **Confluent-kafka thread-safety.** A single `Consumer` instance can only
   be used from one thread for `poll()`. Look for misuse.

---

## Cross-track checklist

Apply to both languages:

- [ ] All endpoints have input validation that returns `400` (not `500`).
- [ ] Error responses have a consistent shape, not stack traces.
- [ ] Logging is structured (JSON) and includes a correlation/event id.
- [ ] No secrets in committed config files.
- [ ] At least integration tests on the new code paths.
- [ ] README covers: design choices, what was skipped, how to run.
- [ ] Candidate flagged or fixed at least one issue in the supplied code
  and documented it. Strong signal — they're reading the code, not
  just adding to it. The candidate-facing doc explicitly invites this,
  so absence is mildly negative.

---

## Suggested rubric

The candidate is expected to do **both** languages. A submission with only
one side covered is a downgrade regardless of quality on the side they
attempted.

| Tier              | Profile                                                                  |
|-------------------|--------------------------------------------------------------------------|
| **Strong hire**   | Both languages covered with quality. At least one senior-tier task attempted and done well. Spotted multiple traps unprompted (especially: idempotency / payload / role / timezone / JWT). Improved or flagged issues in the supplied code. Clean tests. README justifies non-obvious decisions. |
| **Hire**          | Both languages covered. Mid-tier tasks completed cleanly. Some traps caught, some missed. Tests for happy path. README explains what was done and what was skipped. |
| **Borderline**    | Both languages attempted, but with one or more **Must** trap missed (especially: 404 returned as 500, JWT secret in repo, idempotency broken, page size unbounded). OR coverage is uneven — strong on one side, perfunctory on the other. Talk to them in the follow-up interview. |
| **No hire**       | Only one language covered with no good reason. OR a task doesn't work end-to-end on a clean checkout. OR the code shows fundamental misunderstanding (e.g., parsing JWT manually, no parameter binding in SQL, threading misuse with confluent-kafka). |

## Stress tests for ambiguous cases

If the submission looks polished and you can't tell tier:

1. **Java Statistics:** insert 100k synthetic rows, hit `/stats/summary`. If
   it takes >2s on a laptop, they didn't index or aggregate at the DB level.

2. **Java Authentication:** send a JWT with the algorithm header swapped to
   `none` and an empty signature. If the API accepts it, they have a CVE.

3. **Python Health & status:** POST 5 events and immediately query
   `/events/{first_id}/status`. The status should be deterministic and
   eventually consistent — if it flips between `pending` and `processed`
   randomly, their indexing is racy.

4. **Python Concurrency:** start the consumer, POST 1000 events with key
   `partition-1`, then `kill -TERM` mid-processing. After restart, count
   Minio objects with key prefix matching those events. Missing or
   duplicated → fail.