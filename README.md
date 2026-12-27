# Fileman MCP

A read-only introspection agent for a single VM, exposed as an **MCP server** so an LLM
client (GitHub Copilot, Claude, …) can investigate the machine directly.

## What the MCP server can do

| Tool                     | What it does                                                                                                                                                                                                        |
|--------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **`get_server_info`**    | Returns the **server name**, host, the one log directory it can read, whether that directory is readable, the MCP endpoint, the active search engine and uptime. Ask this first when several agents are registered. |
| **`summarize_logs`**     | **Counts how often each kind of line occurs** instead of returning lines. Turns a hundred thousand errors into a handful of counted patterns. The tool to reach for when you do not yet know what is wrong.         |
| **`list_log_files`**     | **Lists files** in the log directory. Log-like extensions by default; `allFiles=true` lists everything. Optional glob, recursion, `modifiedSince` window, and sort by date / size / name.                           |
| **`search_logs`**        | **Searches inside files** — via the system **`grep`** / **`zgrep`** binaries, falling back to a built-in Java scanner. Literal or regex, case-insensitive by default, N lines of context, rotated `*.gz` included.  |
| **`read_log_file`**      | Reads a window of lines from a given line number, for paging.                                                                                                                                                       |
| **`tail_log_file`**      | Reads the last N lines — what a service is doing right now.                                                                                                                                                         |
| **`fetch_log_file`**     | **Downloads a file to disk**, returned base64-encoded and byte-identical. Small files only; larger ones stream from the REST endpoint below.                                                                        |
| **`get_system_metrics`** | CPU usage (total, per core, load averages), memory and swap, OS version, uptime, process/thread counts.                                                                                                             |
| **`get_disk_usage`**     | **Free and used space, and inodes, per mounted file system**, fullest first. Needs no sampling, so it is the cheapest check here. Flags which file system holds the log directory.                                  |
| **`list_processes`**     | Running processes with CPU share, resident memory, owner, start time and command line. Filterable and sortable.                                                                                                     |

Nothing here modifies the machine. Every tool is marked `readOnlyHint = true`.

Each tool is mirrored by a documented REST endpoint, so the same functionality can be
exercised with `curl` or Swagger UI without an MCP client — including
`GET /api/logs/download`, which **streams a file of any size** as an attachment.

- **MCP endpoint:** `http://<host>:8080/mcp` (Streamable-HTTP)
- **Swagger UI:** `http://<host>:8080/swagger-ui.html`
- **OpenAPI document:** `http://<host>:8080/v3/api-docs`

---

## Table of contents

- [How it is meant to be deployed](#how-it-is-meant-to-be-deployed)
- [Quick start](#quick-start)
- [Connecting an MCP client](#connecting-an-mcp-client)
- [MCP tools in detail](#mcp-tools-in-detail)
- [REST API](#rest-api)
- [Configuration reference](#configuration-reference)
- [Security model](#security-model)
- [Architecture](#architecture)
- [Building and testing](#building-and-testing)
- [Known limitations](#known-limitations)

---

## How it is meant to be deployed

One instance **on** each machine you want to inspect. The agent reads the local
`/proc`-equivalent through OSHI and a local log directory; it does not SSH anywhere and has
no notion of a fleet.

```
┌──────────────────────┐          Streamable-HTTP           ┌────────────────────────────┐
│  LLM client          │  ───────────────────────────────►  │  VM: app-prod-01           │
│  (Copilot / Claude)  │        http://host:8080/mcp        │  ┌──────────────────────┐  │
└──────────────────────┘                                    │  │ fileman-mcp (JVM)    │  │
                                                            │  └───────┬──────────────┘  │
                                                            │          │ reads           │
                                                            │  ┌───────▼───────┐         │
                                                            │  │ /var/log/...  │         │
                                                            │  │ grep / zgrep  │         │
                                                            │  │ OSHI → CPU,   │         │
                                                            │  │ mem, procs    │         │
                                                            │  └───────────────┘         │
                                                            └────────────────────────────┘
```

To cover several machines, run one agent per machine and register each as a separate MCP
server in the client.

## Quick start

Requirements: **JDK 21+** (the build declares a Java 21 toolchain). `grep` and `zgrep` are
used when present but are not required.

```bash
./gradlew build
./gradlew bootRun
```

That works with no arguments: the default log directory is `sample_logs/`, a committed
fixture of five fake microservices logging in five different formats. See
[sample_logs/README.md](sample_logs/README.md) for a step-by-step end-to-end walkthrough
against it — every tool, with the numbers you should get back.

On a real host, point it somewhere real:

```bash
java -jar build/libs/fileman-mcp-0.0.1-SNAPSHOT.jar \
  --fileman.logs.directory=/var/log/myapp
```

Or via environment variables, which is usually nicer for a service unit:

```bash
FILEMAN_LOGS_DIRECTORY=/var/log/myapp \
SERVER_PORT=8080 \
java -jar build/libs/fileman-mcp-0.0.1-SNAPSHOT.jar
```

Smoke-test it without an MCP client (these hit the fixture as-is):

```bash
curl 'http://localhost:8080/api/server/info'
curl 'http://localhost:8080/api/logs/files?allFiles=true&sortBy=SIZE'
curl 'http://localhost:8080/api/logs/summary?filter=ERROR&modifiedSince=2h'
curl 'http://localhost:8080/api/system/disk'
curl 'http://localhost:8080/api/logs/search?query=ERROR&contextLines=3'
curl -OJ 'http://localhost:8080/api/logs/download?path=app/application.log'
curl 'http://localhost:8080/api/system/metrics'
curl 'http://localhost:8080/api/system/processes?sortBy=MEMORY&limit=10'
```

If `fileman.logs.directory` does not exist the application still starts — it logs a warning
and every log tool returns a clear error. That is deliberate: a mistyped path should not
prevent you from reaching `get_server_info` or the metrics tools to find out why.

> **After a fresh clone, run `python3 sample_logs/generate.py sample_logs`.** Git does not
> preserve modification times, so every fixture file arrives stamped with the checkout time
> and the `modifiedSince` examples stop distinguishing anything until you refresh them.

## Connecting an MCP client

**Claude Code / Claude Desktop** (`claude mcp add`, or the MCP config file):

```json
{
  "mcpServers": {
    "fileman-app-prod-01": {
      "type": "streamable-http",
      "url": "http://app-prod-01:8080/mcp"
    }
  }
}
```

**VS Code / GitHub Copilot** (`.vscode/mcp.json`):

```json
{
  "servers": {
    "fileman-app-prod-01": {
      "type": "http",
      "url": "http://app-prod-01:8080/mcp"
    }
  }
}
```

Name the entry after the machine. The name is what the model sees, and
`fileman-app-prod-01` makes it obvious which host a tool call will hit — `fileman` does not.
`get_server_info` lets the model confirm it independently.

## MCP tools in detail

The intended workflow, when you know nothing yet: **`get_server_info`** to confirm the target
→ **`get_disk_usage`** and **`summarize_logs`** (both cheap, and between them they name the
problem surprisingly often) → **`search_logs`** to locate specific hits →
**`read_log_file`** to read around one. When the symptom is load rather than errors:
**`get_system_metrics`** to spot pressure → **`list_processes`** to attribute it.

### `get_server_info`

No parameters. Returns `name`, `version`, `hostname`, `logDirectory`,
`logDirectoryReadable`, `mcpEndpoint`, `searchEngine` (`grep` or `java`), `startedAt`,
`uptimeSeconds`.

The server name comes from `spring.ai.mcp.server.name` — the same value advertised during
the MCP handshake, so what a client shows in its server list and what this tool reports
cannot drift apart. `logDirectoryReadable` is the first thing to check when a search
unexpectedly returns nothing.

### `list_log_files`

Lists files under the configured directory.

| Parameter       | Type    | Required | Default                      | Description                                                                                                                                              |
|-----------------|---------|----------|------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------|
| `pattern`       | string  | no       | `fileman.logs.include-globs` | File glob. Without a `/` it filters on the file **name** (`*.log`, `nginx-error*`); with a `/` on the **path** relative to the log root (`nginx/*.log`). |
| `recursive`     | boolean | no       | `true`                       | Descend into sub-directories.                                                                                                                            |
| `allFiles`      | boolean | no       | `false`                      | Ignore the log-extension filter and list every file — config files, archives, anything. An explicit `pattern` always wins over this flag.                |
| `modifiedSince` | string  | no       | no bound                     | Only files written at or after this time. See the format table below.                                                                                    |
| `sortBy`        | enum    | no       | `MODIFIED`                   | `MODIFIED` (newest first), `SIZE` (largest first — how you find what filled the disk) or `NAME`. Applied **before** the limit.                           |
| `limit`         | integer | no       | server max                   | Maximum number of files.                                                                                                                                 |

Returns `path` (relative, always `/`-separated), `sizeBytes`, `lastModifiedEpochMillis`,
`lastModified` (ISO-8601). Feed `path` into the other tools.

#### The `modifiedSince` format

Three spellings, accepted anywhere the parameter appears:

| Form              | Examples                                            | Meaning                 |
|-------------------|-----------------------------------------------------|-------------------------|
| shorthand         | `30s`, `15m`, `2h`, `3d`                            | within the last …       |
| ISO-8601 duration | `PT15M`, `P1D`                                      | within the last …       |
| absolute instant  | `2026-07-26T09:00:00Z`, `2026-07-26T11:00:00+02:00` | at or after that moment |

The shorthand exists because it is what a model reaches for unprompted, and asking an LLM to
subtract fifteen minutes from the current time and format the result as ISO-8601 is a
reliable way to get a wrong answer.

### `search_logs`

The main diagnostic tool: find a stack trace, error code, request id or timestamp without
knowing which file it is in.

| Parameter       | Type    | Required | Default       | Description                                                        |
|-----------------|---------|----------|---------------|--------------------------------------------------------------------|
| `query`         | string  | **yes**  | —             | Literal text unless `regex` is true.                               |
| `regex`         | boolean | no       | `false`       | Interpret `query` as a regular expression.                         |
| `ignoreCase`    | boolean | no       | `true`        | Case-insensitive matching.                                         |
| `pattern`       | string  | no       | all log files | File glob, same semantics as `list_log_files`.                     |
| `modifiedSince` | string  | no       | no bound      | Only search files written at or after this time.                   |
| `contextLines`  | integer | no       | `0`           | Lines returned on each side of a match. Use 3–10 for stack traces. |
| `maxMatches`    | integer | no       | `100`         | Match limit, capped by `fileman.logs.max-matches`.                 |

Returns `{ query, regex, engine, filesScanned, filesSkipped, matchCount, truncated, matches[] }`,
each match carrying `path`, `lineNumber`, `line`, `before[]`, `after[]`.

- `engine` is `grep` or `java` — which implementation actually ran.
- `truncated = true` means the limit was hit and more matches exist; narrow the query.
- `filesSkipped` counts files skipped for exceeding `fileman.logs.max-file-size-bytes`.
- `*.gz` files are searched with `zgrep`, or decompressed on the fly by the Java engine.
- `modifiedSince` filters **whole files** by mtime, not individual lines. That is what makes
  a search fast in a directory holding months of rotated logs, but note the consequence: a
  file that is still being appended to is read in full, so matches older than the window can
  still come back. Line-level time filtering would need a configured timestamp format per
  deployment, and is deliberately not implemented.

**How the two engines relate.** With `fileman.logs.system-grep-enabled` (the default) the
server shells out to `grep` — and `zgrep` for `*.gz` — because on a multi-gigabyte log that
is far faster than a JVM scan. When the binary is missing, which is every Windows host and
most minimal containers, it silently uses the built-in Java scanner instead. The two are
kept behaviourally identical, and there are tests asserting they return the same matches for
the same input, so `engine` tells you *how* the answer was produced, not *what* it means.

### `read_log_file`

A window of lines starting at a given line number. Page by advancing `fromLine` by
`lineCount` while `hasMore` is true.

| Parameter  | Type    | Required | Default | Description                                      |
|------------|---------|----------|---------|--------------------------------------------------|
| `path`     | string  | **yes**  | —       | Path relative to the log root.                   |
| `fromLine` | integer | no       | `1`     | 1-based start line.                              |
| `maxLines` | integer | no       | `200`   | Window size, capped by `fileman.logs.max-lines`. |

### `tail_log_file`

The last N lines of one file.

| Parameter | Type    | Required | Default | Description                                                   |
|-----------|---------|----------|---------|---------------------------------------------------------------|
| `path`    | string  | **yes**  | —       | Path relative to the log root.                                |
| `lines`   | integer | no       | `100`   | Number of trailing lines, capped by `fileman.logs.max-lines`. |

Both reading tools return `{ path, firstLine, lineCount, hasMore, lines }` and decompress
`*.gz` transparently. `firstLine` is `0` for an empty result. For a tail, `hasMore` means
*earlier* lines exist; for a range read, *later* ones.

### `fetch_log_file`

Returns a whole file base64-encoded so the client can write it to disk.

| Parameter | Type   | Required | Default | Description                    |
|-----------|--------|----------|---------|--------------------------------|
| `path`    | string | **yes**  | —       | Path relative to the log root. |

Returns `{ path, sizeBytes, contentBase64, downloadPath }`. The bytes are **verbatim** — a
`*.gz` comes back still compressed, so the caller ends up with a byte-identical copy.

Base64 inflates the payload by a third and all of it lands in the model's context window, so
the size is capped by `fileman.logs.max-inline-download-bytes` (5 MiB by default). Over that
the call fails with a message naming `downloadPath`, the streaming REST endpoint that has no
limit. `downloadPath` is returned on success too, so the model can always hand the user a
`curl` command instead of relaying bytes.

### `get_system_metrics`

CPU and memory snapshot, plus OS version, uptime, and process/thread counts.

No parameters. Returns `cpu` (`usagePercent`, `perCoreUsagePercent[]`, `loadAverage1m/5m/15m`,
core counts, model) and `memory` (`totalBytes`, `availableBytes`, `usedBytes`, `usedPercent`,
and the swap equivalents).

> **Latency:** CPU usage is a *rate*, so the call takes two tick samples
> `fileman.metrics.sample-interval` apart. Every call therefore blocks for ~500 ms by
> default. Load averages are `-1` on Windows, which does not report them.

### `get_disk_usage`

No parameters. Returns one entry per mounted file system, fullest first, each with `name`,
`mount`, `type`, `totalBytes`, `usableBytes`, `usedBytes`, `usedPercent`, `totalInodes`,
`freeInodes`, `inodeUsedPercent` and `containsLogDirectory`.

Space is a gauge, not a rate, so unlike `get_system_metrics` this needs no sampling interval
and returns immediately — which makes it the cheapest check in the server and a good first
call when a machine is misbehaving for no obvious reason.

Three fields repay attention:

- **`usableBytes`** is what an unprivileged process can actually write, and it is smaller than
  `totalBytes - usedBytes` because most file systems reserve a slice for root. A disk that
  looks 95% full with zero usable bytes behaves very differently from one that does not.
- **`inodeUsedPercent`** — a file system with free space but no free inodes fails writes with
  the same `ENOSPC` as a full one, and a log directory full of tiny rotated files is a classic
  way to get there.
- **`containsLogDirectory`** flags the file system holding this agent's log root, chosen by
  longest matching mount point. It is the one line connecting a full disk to the logs you came
  to read.

### `list_processes`

| Parameter    | Type    | Required | Default | Description                                                                      |
|--------------|---------|----------|---------|----------------------------------------------------------------------------------|
| `nameFilter` | string  | no       | all     | Case-insensitive substring matched against executable name **and** command line. |
| `sortBy`     | enum    | no       | `CPU`   | `CPU`, `MEMORY`, `PID`, `NAME`, `START_TIME`. Applied **before** the limit.      |
| `limit`      | integer | no       | `20`    | Capped by `fileman.metrics.max-processes`.                                       |

`cpuPercent` follows the convention of `top`: it is a share of **one** core, so a process
saturating four cores reports ~400. A process that appeared during the sampling window has
no delta available, so its lifetime average is reported instead.

## REST API

The REST layer is a thin mirror — it delegates to the same services and adds no behaviour.
Full request/response schemas live in Swagger UI.

| Method | Path                    | MCP equivalent                                                    |
|--------|-------------------------|-------------------------------------------------------------------|
| `GET`  | `/api/server/info`      | `get_server_info`                                                 |
| `GET`  | `/api/logs/summary`     | `summarize_logs`                                                  |
| `GET`  | `/api/logs/files`       | `list_log_files`                                                  |
| `GET`  | `/api/logs/search`      | `search_logs`                                                     |
| `GET`  | `/api/logs/content`     | `read_log_file`                                                   |
| `GET`  | `/api/logs/tail`        | `tail_log_file`                                                   |
| `GET`  | `/api/logs/download`    | `fetch_log_file` (streams instead of inlining; **no size limit**) |
| `GET`  | `/api/system/metrics`   | `get_system_metrics`                                              |
| `GET`  | `/api/system/disk`      | `get_disk_usage`                                                  |
| `GET`  | `/api/system/processes` | `list_processes`                                                  |

Query-parameter names match the tool parameter names exactly. A rejected path, an invalid
glob or a broken regular expression is caller error and returns **400** with
`{ timestamp, status, error, message }` — not 500, which would send anyone debugging the
agent looking in the wrong place.

`/api/logs/download` sets `Content-Disposition: attachment` and streams from disk, so
`curl -OJ` saves the file under its original name and a multi-gigabyte log never lands in
heap.

## Configuration reference

All settings live in `src/main/resources/application.yml` and can be overridden with the
usual Spring Boot mechanisms (`--key=value`, `KEY_WITH_UNDERSCORES`, external
`application.yml`).

### `fileman.logs.*`

| Key                         | Default                           | Purpose                                                                                                                                                            |
|-----------------------------|-----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `directory`                 | `./sample_logs`                   | **The only directory the server may read.** Defaults to the committed fixture; set this per host.                                                                  |
| `include-globs`             | `*.log`, `*.txt`, `*.out`, `*.gz` | What counts as a log file when the caller supplies no pattern and does not pass `allFiles`.                                                                        |
| `max-lines`                 | `2000`                            | Ceiling on lines per read/tail call.                                                                                                                               |
| `max-files`                 | `500`                             | Ceiling on files per listing.                                                                                                                                      |
| `max-matches`               | `500`                             | Ceiling on matches per search.                                                                                                                                     |
| `max-context-lines`         | `20`                              | Ceiling on context lines per match.                                                                                                                                |
| `max-patterns`              | `100`                             | Ceiling on patterns per summary.                                                                                                                                   |
| `max-distinct-patterns`     | `50000`                           | Memory guard for summarising. After this many distinct patterns, new ones stop being tracked and the summary is flagged `truncated`. Known counts stay exact.      |
| `max-file-size-bytes`       | `1073741824` (1 GiB)              | Files larger than this are skipped during search, to keep call latency bounded.                                                                                    |
| `max-inline-download-bytes` | `5242880` (5 MiB)                 | Ceiling on `fetch_log_file`. Does **not** apply to `/api/logs/download`.                                                                                           |
| `system-grep-enabled`       | `true`                            | Use `grep`/`zgrep` for searching. Falls back to the Java scanner automatically when absent, so this can stay true on Windows. Set false to force the Java scanner. |
| `grep-command`              | `grep`                            | Name of, or absolute path to, the `grep` binary.                                                                                                                   |
| `zgrep-command`             | `zgrep`                           | Name of, or absolute path to, the `zgrep` binary.                                                                                                                  |
| `grep-timeout`              | `30s`                             | A single grep invocation is killed after this and the search fails.                                                                                                |

The `max-*` values are **caps, not defaults**: a caller asking for 10 000 lines gets
`max-lines`, silently clamped rather than rejected. The exception is
`max-inline-download-bytes`, which rejects — silently truncating a file someone is about to
save would be worse than an error.

### `fileman.metrics.*`

| Key               | Default | Purpose                                                                                                                             |
|-------------------|---------|-------------------------------------------------------------------------------------------------------------------------------------|
| `sample-interval` | `500ms` | Gap between the two CPU tick samples. Longer is smoother, shorter is faster. This is the floor on the latency of both system tools. |
| `max-processes`   | `200`   | Ceiling on processes per listing.                                                                                                   |

### `spring.ai.mcp.server.*`

| Key                                               | Value here    | Note                                                                                             |
|---------------------------------------------------|---------------|--------------------------------------------------------------------------------------------------|
| `name`                                            | `fileman-mcp` | Advertised in the MCP handshake and returned by `get_server_info`. Worth setting per host.       |
| `protocol`                                        | `STREAMABLE`  | Streamable-HTTP. `SSE` is deprecated; `STDIO` would only work for a client on this same machine. |
| `type`                                            | `SYNC`        | All tool methods are blocking. A `SYNC` server ignores reactive methods and vice versa.          |
| `streamable-http.mcp-endpoint`                    | `/mcp`        | Where clients connect.                                                                           |
| `streamable-http.keep-alive-interval`             | `30s`         | Periodic ping so dead connections are noticed.                                                   |
| `capabilities.resource` / `prompt` / `completion` | `false`       | None are implemented; advertising them would invite calls that return nothing.                   |

## Security model

**What is enforced.** All file access is confined to `fileman.logs.directory` by a single
gate, `LogPathResolver`, which every read, download and search passes through. It rejects:

- paths escaping the root (`../../etc/passwd`) — resolved and normalised, then checked with
  `startsWith`;
- absolute paths outside the root (`/etc/passwd`) — same check catches these, because
  `resolve` on an absolute path returns it unchanged;
- symlinks inside the root pointing outside it — the *real* path is compared against the
  *real* root;
- anything that is not an existing, readable regular file.

These rules are unit-tested directly in `LogPathResolverTest` rather than through the
service, because they are the security boundary.

**Shelling out to grep is fenced in.** `SystemGrepSearcher` is the one place that starts a
process, and:

- the command is an **argument list** handed to `ProcessBuilder` — there is no shell, so a
  query containing `; rm -rf /` is just a string grep looks for;
- the query is passed via `-e` and the file after `--`, so neither can be mistaken for a
  flag however it starts;
- one file per invocation with `-h`, so no file name has to be parsed out of grep's output;
- every invocation is bounded by `-m` and killed after `grep-timeout`;
- only `grep` and `zgrep` are ever invoked, and neither modifies its input.

There are tests asserting that a shell-looking query is searched for literally and does not
execute, and that a query starting with `-` is not taken as an option.

**What is not enforced — read this before exposing the port.**

> The MCP endpoint and the REST API are **unauthenticated**. Anyone who can reach the port
> can read *and download* every file matching `include-globs` under the log directory — or
> every file at all, via `allFiles=true` — and enumerate every process with its full command
> line, which routinely contains secrets passed as flags.

The download endpoint raises the stakes: this is not just log reading, it is bulk file
exfiltration from that directory. Before exposing this beyond a trusted network, do at least
one of:

- bind to localhost and reach it over an SSH tunnel;
- restrict the port with a host firewall / security group to the operator's address;
- put a reverse proxy with authentication in front of `/mcp` and `/api/**`;
- add `spring-boot-starter-security` and a filter chain requiring a bearer token or API key.

Also run the process as a **dedicated unprivileged user** with read access only to the log
directory. The agent never needs to write anything.

## Architecture

Packages are organised by feature, not by layer, so everything about logs sits together:

```
com.example.filemanmcp
├── FilemanMcpApplication      @SpringBootApplication + @ConfigurationPropertiesScan
├── config
│   ├── LogsProperties         fileman.logs.*
│   ├── MetricsProperties      fileman.metrics.*
│   ├── OshiConfig             single shared SystemInfo bean
│   └── OpenApiConfig          OpenAPI document metadata
├── log
│   ├── LogPathResolver        the security gate — all file access goes through it
│   ├── LogService             list / tail / read / download / search / summarize orchestration
│   ├── LogSearcher            engine interface …
│   ├── JavaLogSearcher        … streaming scan in pure Java, always available
│   ├── SystemGrepSearcher     … grep / zgrep, the only process this project starts
│   ├── LogLineSummarizer      pattern counting, one streaming pass, bounded memory
│   ├── LineNormalizer         what makes two lines "the same event"
│   ├── SinceParser            15m / PT15M / absolute instant → Instant
│   ├── SearchSpec             validated, clamped search parameters
│   ├── SummarySpec            validated, clamped summary parameters
│   ├── LogReaders             opening a file: transparent gzip, lenient decoding
│   ├── LogAccessException     caller error → MCP tool error, or HTTP 400
│   ├── LogTools               @McpTool surface
│   ├── LogController          REST surface, including the streaming download
│   └── model/                 LogFileInfo, LogFileSortField, LogContent, LogSearchMatch,
│                              LogSearchResult, LogPattern, LogSummary, FileDownload
├── system
│   ├── SystemService          OSHI-backed metrics, disk usage and process listing
│   ├── SystemTools            @McpTool surface
│   ├── SystemController       REST surface
│   └── model/                 CpuMetrics, MemoryMetrics, SystemMetrics, FileStoreInfo,
│                              ProcessInfo, ProcessSortField
├── info
│   ├── ServerInfoService      server identity and effective configuration
│   ├── ServerInfoTools        @McpTool surface
│   ├── ServerInfoController   REST surface
│   └── model/ServerInfo
└── web
    └── ApiExceptionHandler    LogAccessException → 400 (REST only)
```

Three rules hold throughout:

1. **Tools and controllers contain no logic.** Both are adapters over the services. New
   functionality goes in a service and is then exposed twice.
2. **Nothing touches the file system without `LogPathResolver`.**
3. **The two search engines are interchangeable.** Which one runs is a performance decision;
   callers get the same answer either way.

Reading is deliberately forgiving about encoding: log files routinely contain bytes that are
not valid UTF-8, and a single corrupt line must not fail an investigation, so malformed input
is replaced rather than rejected. Listing, reading, searching and summarising all stream, so
memory use is bounded by the requested result size, not by file size — summarising is bounded
by the number of *distinct* patterns instead, and that too is capped. The one exception is
`fetch_log_file`, which must materialise the file to encode it, and is capped for exactly
that reason.

Timestamps cross the wire as **ISO-8601 strings** (plus epoch millis where sorting matters)
rather than as `Instant`, so results do not depend on which `ObjectMapper` a given surface
happens to use.

## Building and testing

```bash
./gradlew build          # compile + test + jar
./gradlew test           # tests only
./gradlew bootRun --args='--fileman.logs.directory=/var/log'
```

| Suite                        | Covers                                                                                                                                                                                                                                                                                                                                                                                                                         |
|------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `LogPathResolverTest`        | Traversal, absolute paths, symlink escape, blank/missing/directory paths, unreadable root.                                                                                                                                                                                                                                                                                                                                     |
| `LogServiceTest`             | Glob semantics, `allFiles`, recursion, ordering and `sortBy`, `modifiedSince` filtering, tail/read boundaries and clamping, gzip reading and searching, literal vs regex search, case sensitivity, context windows, truncation, size skipping, malformed bytes, download encoding and limits, and summary grouping, ordering, clamping and the distinct-pattern guard. Pins the **Java** engine, which is what every host has. |
| `LineNormalizerTest`         | The grouping rules behind `summarize_logs`: each timestamp format, UUIDs, IPs, hex, numbers, whitespace, and that two occurrences of one event share a key while two different events do not.                                                                                                                                                                                                                                  |
| `SinceParserTest`            | Every accepted `modifiedSince` spelling and the rejection message. These are what a model actually sends, and getting them wrong silently changes which files are read.                                                                                                                                                                                                                                                        |
| `SystemGrepSearcherTest`     | The **grep** engine: literal and regex matching, case sensitivity, limits, `zgrep` on `*.gz`, shell-injection and option-injection safety, and **parity with the Java engine** on isolated, adjacent and gap-separated matches. Skips itself when `grep` is absent.                                                                                                                                                            |
| `FilemanMcpApplicationTests` | Context starts with MCP auto-configuration; all three surfaces are wired; `get_server_info` reflects the running configuration; `get_disk_usage` reports real file systems and finds the log directory on exactly one of them.                                                                                                                                                                                                 |

The service tests use `@TempDir` and construct the services directly — no Spring context —
so they run in well under a second.

### Toolchain

| Component              | Version                           |
|------------------------|-----------------------------------|
| Spring Boot            | 4.2.1                             |
| Spring AI (MCP server) | 2.1.1                             |
| Java                   | 21                                |
| Gradle wrapper         | 9.9.4                             |
| OSHI                   | 7.9.1                             |
| springdoc-openapi      | 3.3.1                             |
| Lombok                 | managed by the Boot BOM (1.18.48) |

These versions are coupled: **Spring AI 2.1 is built against Spring Boot 4.2**, and springdoc 3.x
is the Spring Boot 4 line (2.x is for Boot 3.x). Downgrading Boot means downgrading Spring
AI to 1.1.x as well.

## Known limitations

- **No authentication.** See [Security model](#security-model). This is the first thing to
  add before the port leaves a trusted network, and the download endpoint makes it more
  urgent than it was.
- **`tail` scans the whole file.** It streams with a bounded line buffer, so memory is fine,
  but time is `O(file size)`. On multi-gigabyte files a reverse block read would be faster;
  the simple version was chosen because it is obviously correct. `max-file-size-bytes` bounds
  search but not tail.
- **Search is sequential** across files, one grep invocation per file, in path order. Fine
  for tens of files; a wide directory with a broad query will be slow.
- **grep flag portability.** The invocation uses `-h -n -m -e --binary-files=text` and `-C`,
  all of which GNU and BSD grep support. An unusual `grep` that rejects one of them will make
  searches fail with its own error message; set `system-grep-enabled: false` to fall back.
- **Only `.gz` is decompressed.** `.zip`, `.bz2`, `.xz` and `.zst` archives are listed and
  can be downloaded, but not read or searched in place.
- **Time filtering is per file, not per line.** `modifiedSince` compares file mtime, so it
  narrows *which files* are read, not which lines come back. A true line-level `since`/`until`
  would need a configured timestamp format per deployment; the display-only timestamps in
  `summarize_logs` deliberately stop short of that.
- **Metrics are point-in-time.** There is no history, no aggregation and no `/actuator`
  exposure. The ~500 ms sampling cost makes this a poor scrape target — it is built for a
  human or a model asking a question, not for a polling loop.
- **Single log root.** One directory per instance; there is no named-source list
  (`app`, `nginx`, `system`).

## Licence

MIT — see [LICENSE](LICENSE).
