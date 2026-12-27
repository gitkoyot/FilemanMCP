# CLAUDE.md

Guidance for AI coding agents working in this repository. For what the project *is* and how
to run it, read [README.md](README.md) first — this file covers only how to change it
without breaking it.

## What this project is, in one paragraph

A Spring Boot agent that runs **on** a VM and exposes read-only introspection of that VM —
listing, reading, searching, summarising and downloading files under one configured directory,
plus CPU, memory, disk and process metrics — twice: as MCP tools over Streamable-HTTP at
`/mcp`, and as a REST API documented with OpenAPI. One instance per machine. It never modifies
anything and never reaches another host. The only process it starts is `grep`/`zgrep`, under
the rules in invariant 2 below.

The consumer is a model diagnosing an incident, not a dashboard. That shapes every design
call here: a tool should answer "why is this machine unhappy" in one or two round trips, and
return something a model can act on rather than a wall of text it has to summarise itself.
`summarize_logs` exists precisely because `search_logs` failed that test on a busy log.

## Commands

```bash
./gradlew build                                              # compile + test + jar
./gradlew test                                               # tests only
./gradlew test --tests 'com.example.filemanmcp.log.*'        # one package
./gradlew bootRun                                            # runs against sample_logs/
./gradlew bootRun --args='--fileman.logs.directory=/var/log' # or a real directory
python3 sample_logs/generate.py sample_logs                  # refresh the fixture's mtimes
```

There is no linter or formatter configured. Match the surrounding style: tabs for
indentation in `build.gradle`, four spaces in Java, `this.` on field access, fields and
constructor injection (never `@Autowired` on fields in `main`).

## Lombok

Lombok is on the classpath (`compileOnly` + `annotationProcessor`, version managed by the
Boot BOM) and is the default way to avoid boilerplate. Use it:

- **`@Slf4j`** instead of a hand-written `LoggerFactory.getLogger(...)` field. The field is
  called `log`, so do not name a local variable or parameter `log`.
- **`@RequiredArgsConstructor`** on any `@Service` / `@Component` / `@RestController` whose
  constructor only assigns final fields. Constructor argument order follows **field
  declaration order** — reordering fields silently reorders a positional `new` call in the
  tests, so check `LogServiceTest` and `SystemGrepSearcherTest` if you move one.
- **`@Getter` / `@Setter`** on the `@ConfigurationProperties` classes. Keep the field
  Javadoc: the configuration-processor still reads it for IDE metadata.
- **`@UtilityClass`** for static helpers (`LogReaders`).

Where it is deliberately *not* used, and why — do not "finish the job" here:

- `LogPathResolver` and `LogService` keep hand-written constructors, because both do real
  work (deriving the root and warning about it; compiling the include globs once).
- `LogPathResolver.root()` stays hand-written rather than `@Getter`, which would rename it
  to `getRoot()` across every call site for nothing.
- DTOs are **records**, not `@Data` classes. Records give equality and immutability for
  free, and Spring AI's schema generator is happiest with them.

## Non-negotiable invariants

Break one of these and the change is wrong regardless of whether it compiles.

1. **All file access goes through `LogPathResolver.resolve(String)`.** It is the security
   boundary: it rejects traversal, absolute paths outside the root, symlink escapes, and
   non-files. Never call `Files.*` on a caller-supplied path anywhere else, and never pass
   one to a subprocess. If you add a new file operation, it resolves first.
2. **`grep` and `zgrep` are the only subprocesses, and only via `SystemGrepSearcher`.**
   They are permitted because they are read-only and much faster than a JVM scan on a large
   file. The rules that make it safe are not optional: build an **argument list** for
   `ProcessBuilder` (never a shell string, never `sh -c`), pass the query with `-e` and the
   file after `--` so neither can be read as a flag, bound the run with `-m` and a timeout,
   and drain the output on a separate thread so the timeout actually applies. Do not add a
   third binary, and do not interpolate caller input into a command string anywhere.
3. **The server stays read-only.** No writing, deleting, truncating, rotating, or killing
   processes. Every `@McpTool` carries `readOnlyHint = true, destructiveHint = false`. A tool
   that changes the machine does not belong here.
4. **Tools and controllers contain no logic.** `LogTools` / `SystemTools` /
   `ServerInfoTools` and the three controllers are adapters. Behaviour lives in `LogService`,
   `SystemService` and `ServerInfoService`. A change that adds an `if` to a controller is
   misplaced.
5. **Both surfaces stay in sync.** New capability = service method + `@McpTool` +
   REST endpoint, with matching parameter names. A capability reachable from only one
   surface is a bug — the REST layer exists so the MCP behaviour can be exercised with
   `curl`. The one deliberate asymmetry is download: `fetch_log_file` inlines base64 with a
   size cap, `/api/logs/download` streams without one, because MCP is a bad transport for
   bulk bytes.
6. **Everything streams, except the base64 fetch.** File operations read line-by-line with
   bounded buffers, and the REST download hands a `FileSystemResource` to the container.
   Never `Files.readAllLines` or `Files.readString` on a log file; these reach gigabytes. The
   sole `Files.readAllBytes` is in `LogService.download`, guarded by
   `max-inline-download-bytes` — do not add another. Summarising holds state proportional to
   the number of *distinct* patterns, which is why `max-distinct-patterns` exists; any new
   aggregation needs an equivalent bound.
7. **Results are clamped, not rejected.** A caller asking for 10 000 lines gets
   `max-lines`. Use the private `clamp(Integer value, int fallback, int min, int max)`
   helper; `null` means "use the default". The exception is the inline download limit, which
   throws: silently truncating a file someone is about to save would be worse than an error.
8. **The two search engines must agree.** `JavaLogSearcher` and `SystemGrepSearcher` are
   interchangeable by contract. If you change matching, context or ordering in one, change
   the other and extend the parity tests in `SystemGrepSearcherTest`.

## Versions are coupled — do not bump one alone

| Component         | Version | Constraint                                   |
|-------------------|---------|----------------------------------------------|
| Spring Boot       | 4.2.1   | Spring AI 2.1 is built against Boot 4.2.     |
| Spring AI         | 2.1.1   | Boot 3.x would force Spring AI 1.1.x.        |
| springdoc-openapi | 3.3.1   | 3.x is the Boot 4 line; 2.x is for Boot 3.x. |
| Java              | 21      | Toolchain in `build.gradle`.                 |
| OSHI              | 7.9.1   | 7.x removed `getResidentSetSize()`.          |
| Lombok            | managed | Version comes from the Boot BOM (1.18.48).   |
| Gradle wrapper    | 9.9.4   | —                                            |

Two API details that are easy to get wrong from memory:

- MCP annotations live in **`org.springframework.ai.mcp.annotation`** (`McpTool`,
  `McpToolParam`) — *not* `org.springaicommunity.*` (the old incubator) and not
  `...mcp.server.annotation` (which some blog posts claim). Verified against the 2.1.1
  jar.
- `@McpToolParam` has **no `name()` attribute**. Parameter names come from reflection, which
  works because the Spring Boot Gradle plugin compiles with `-parameters`. If you ever
  replace that plugin, add the flag explicitly or every tool schema loses its argument names.
- OSHI 7 removed `OSProcess.getResidentSetSize()`. Use `getResidentMemory()` (matches `ps`
  and `top`). For the same reason this code writes its own `Comparator<ProcessInfo>` instead
  of using `ProcessSorting.RSS_DESC`.

## Conventions

### Configuration

Two `@ConfigurationProperties` classes, `LogsProperties` (`fileman.logs.*`) and
`MetricsProperties` (`fileman.metrics.*`), picked up by `@ConfigurationPropertiesScan`.
They are mutable classes with defaults on the fields — not records — so a partial
`application.yml` still binds and so tests can construct them with `new` and tweak one
value. Keep the Javadoc on each field: the configuration-processor turns it into IDE
autocompletion metadata.

New tunables go in one of these two classes, never read directly with `@Value`.

### Search engines

`LogService.search` validates and clamps into a `SearchSpec`, walks and filters the
candidate files via the shared private `candidates(...)` helper, then hands them to whichever
`LogSearcher` is active. `summarize` uses the same helper with a `SummarySpec`. Neither engine
nor the summarizer resolves caller input or re-validates; all receive paths that are already
checked.

`SystemGrepSearcher.available()` probes once with `grep --version` and caches the result, so
a host without grep costs one failed `exec` per JVM. When it is unavailable, or
`system-grep-enabled` is false, `LogService` falls back silently — that is why the build
passes on Windows.

Parsing grep output is the fragile part. grep marks a match with `42:text` and context with
`41-text`, and prints `--` between non-adjacent groups; the bookkeeping in
`SystemGrepSearcher.parse` reproduces `JavaLogSearcher` exactly, including two matches close
enough to appear in each other's context. Unparseable lines are skipped rather than trusted,
because stderr is merged into stdout on purpose so a failure has a usable message.

### Summarising

`LineNormalizer` decides what counts as "the same event", so the whole value of
`summarize_logs` rests on it. Two failure modes, both bad: over-normalising merges genuinely
distinct problems, under-normalising produces one pattern per line and says nothing. The
current rules err towards merging, because the raw lines are always one `search_logs` call
away. Any change here needs a `LineNormalizerTest` case on both sides of the line.

The timestamps it extracts are **display-only** — matched by regex, never parsed into an
`Instant`. That is deliberate: parsing would need a configured format per deployment, and no
ordering or filtering decision is allowed to depend on it. Do not quietly promote them to
real timestamps.

### Time filtering

`SinceParser` accepts a shorthand (`15m`), an ISO duration (`PT15M`) and an absolute instant.
The shorthand is the point of it — a model asked to subtract fifteen minutes and format
ISO-8601 gets it wrong often enough to matter. `modifiedSince` filters on **file mtime**, so
it selects files rather than lines; the README says so plainly and the tool descriptions warn
that a still-appended file is read in full. Do not describe it as a line-level filter.

### DTOs

Records in `log/model`, `system/model` and `info/model`, annotated with `@Schema` for
OpenAPI. Timestamps
cross the wire as **ISO-8601 strings**, with an extra epoch-millis field where sorting
matters (`LogFileInfo`, `ProcessInfo`). Do not introduce `Instant` fields: the MCP and REST
surfaces may serialise with different `ObjectMapper` configurations, and a string is
unambiguous for both. Do not add polymorphic or generic-interface return types — Spring AI's
JSON schema generator degrades on them.

### Error handling

Caller error → `LogAccessException` with a message safe to show a caller. Spring AI turns a
thrown exception into an MCP tool error; `ApiExceptionHandler` maps it to HTTP 400 for REST.
Do not add checked exceptions to service signatures, and do not let an `IOException` escape
— wrap it.

### Tool descriptions are the product

`@McpTool` descriptions are written **for a model, not a developer**: when to reach for the
tool, how it composes with the others, and what the units mean. That prose is what decides
whether a model picks the right tool, so treat it as production code. Same for
`@McpToolParam` descriptions — include an example value.

Tool names are `snake_case` verbs (`list_log_files`, `get_system_metrics`).

### Glob semantics

A pattern **without** `/` matches the file **name** (`*.log`); **with** `/` it matches the
**path relative to the log root** (`nginx/*.log`). This is deliberate — Java's
`glob:**/*.log` does not match a file at the root — and it is tested. Preserve it if you
touch `LogService.matches`.

## Testing expectations

Any change ships with tests.

- `LogPathResolverTest` — the security rules, tested directly rather than through the
  service. **Never delete or weaken these.** Adding a resolver rule means adding a test.
- `LogServiceTest` — glob semantics, `allFiles`, recursion, ordering, tail/read boundaries
  and clamping, gzip reading and searching, literal vs regex search, case sensitivity,
  context windows, truncation, size skipping, malformed bytes, download encoding and limits.
  It sets `system-grep-enabled=false` on purpose: this suite pins the **Java** engine, which
  is the one every host is guaranteed to have. Uses `@TempDir` and constructs the services
  with `new` — no Spring context, so it runs in milliseconds. Keep it that way.
- `SystemGrepSearcherTest` — the **grep** engine, including injection safety and parity with
  the Java engine. Every test begins with `assumeTrue(available())`, so the class skips
  rather than fails on a host without grep. Do not make these tests mandatory; do not delete
  the injection ones.
- `LineNormalizerTest` — the grouping rules, including that two occurrences of one event share
  a key and two different events do not. Both directions matter.
- `SinceParserTest` — every accepted spelling of `modifiedSince`, and the rejection message.
- `FilemanMcpApplicationTests` — context starts and all three surfaces are wired, and
  `get_server_info` reflects the running configuration. It overrides
  `fileman.logs.directory=${java.io.tmpdir}` so the build does not depend on `./sample_logs`
  existing.

**`sample_logs/` is a fixture, not a test dependency.** It is the default
`fileman.logs.directory` and exists so a fresh checkout is explorable and so the end-to-end
walkthrough in `sample_logs/README.md` has something to run against. No unit test may read it
— they all use `@TempDir`, which is what keeps them fast and independent of whatever someone
left in that directory. If you change a log format there, update `sample_logs/README.md`,
which quotes concrete expected counts.

`sample_logs/generate.py` rebuilds it from a fixed seed and stamps explicit mtimes. Regenerate
rather than hand-editing, and re-verify the counts in the walkthrough afterwards.

`SystemService` has no unit tests: it is a thin mapping over OSHI, whose output depends on
the host. If you add real logic there (aggregation, thresholds, derived values), extract it
into a pure function and test that. The one piece with real logic today is the longest-prefix
mount matching behind `containsLogDirectory`, covered indirectly by
`FilemanMcpApplicationTests`, which asserts exactly one file system claims the log directory.

## Where to add things

| Change                         | Where                                                                                                           |
|--------------------------------|-----------------------------------------------------------------------------------------------------------------|
| New log/file capability        | method on `LogService` → record in `log/model` → `@McpTool` in `LogTools` → endpoint in `LogController` → tests |
| New metric                     | method on `SystemService` → record in `system/model` → `SystemTools` → `SystemController`                       |
| New search behaviour           | `SearchSpec` → **both** `JavaLogSearcher` and `SystemGrepSearcher` → parity test                                |
| New grouping rule              | `LineNormalizer` + a `LineNormalizerTest` case for both merge and non-merge                                     |
| New aggregation                | its own `@Component` beside `LogLineSummarizer`, with an explicit memory bound                                  |
| New field in server info       | `ServerInfoService` → `ServerInfo` record                                                                       |
| New tunable                    | `LogsProperties` or `MetricsProperties` + default in `application.yml` + Javadoc                                |
| Support another archive format | `LogReaders` (reading) **and** `SystemGrepSearcher.buildCommand` (which binary)                                 |
| Authentication                 | new `web` config; secure `/mcp` **and** `/api/**` (see README security section)                                 |

## Deliberate omissions — do not "fix" these silently

Each of these was a decision, not an oversight. Raise it before changing it.

- **No authentication.** The known top-priority gap; see the README. Adding it is welcome,
  but it must cover `/mcp` as well as `/api/**`, and it needs a decision on the mechanism.
- **`tail` scans the whole file** rather than seeking backwards. Bounded memory, `O(size)`
  time. Chosen because it is obviously correct; a reverse block reader would be faster but
  is fiddly and untested.
- **Only `.gz` is decompressed.** `.zip`, `.bz2`, `.xz`, `.zst` are listed and downloadable
  but not readable or searchable in place.
- **Search is sequential**, one grep invocation per file. Parallelism would help a wide
  directory but complicates the match limit and result ordering.
- **No line-level time filter.** `modifiedSince` is per file, on purpose — see above.
- **No multi-directory log sources**, no history or aggregation of metrics, no `/actuator`.
  All scoped out. The ~500 ms sampling cost makes this a bad scrape target by construction.
- **MCP resources, prompts and completions are disabled** in `application.yml` because none
  are implemented. If you implement one, flip the corresponding capability flag.
- **All configuration lives in `application.yml`.** The Initializr's
  `application.properties` was deleted on purpose; do not reintroduce it, because two files
  setting the same keys with `.properties` winning is a trap.

## Repository facts

- Package base `com.example.filemanmcp`, artifact `fileman-mcp`, packages organised **by
  feature** (`log`, `system`, `info`) rather than by layer.
- `build/`, `.gradle/` and `.idea/` are gitignored.
- Licence: MIT.
