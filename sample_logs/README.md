# sample_logs — the end-to-end fixture

Five fake microservices, deliberately logging in five different shapes. This is the default
`fileman.logs.directory`, so a fresh checkout has something real to read:

```bash
./gradlew bootRun          # no arguments needed
```

Everything below is a check you can run against it. Nothing here is used by the unit tests —
they use `@TempDir` — so you can edit or regenerate this directory freely.

## What is in here

| Service | File | Format | Lines | mtime at generation |
|---|---|---|---|---|
| **orders-api** | `application.log` | Logback pattern, `yyyy-MM-dd HH:mm:ss,SSS` | 2169 | 3 min ago |
| | `application.log.1.gz` | same, rotated and gzipped | 600 | 2 days ago |
| **payments-gateway** | `payments.log` | ISO-8601 with `Z` | 900 | 12 min ago |
| **auth-service** | `auth.log` | JSON lines | 700 | 40 min ago |
| **nginx-edge** | `access.log` | nginx combined access log | 1100 | 90 min ago |
| | `error.log` | nginx error log, `yyyy/MM/dd HH:mm:ss` | 140 | 95 min ago |
| | `nginx.conf` | **not a log** — outside `include-globs` | 11 | 30 days ago |
| **batch-worker** | `batch.out` | syslog, `MMM dd HH:mm:ss` | 500 | 5 h ago |
| | `last-run-report.txt` | plain text report | 8 | 5 h ago |

That covers all four configured extensions (`.log`, `.out`, `.txt`, `.gz`), one file that is
deliberately *not* a log, and a spread of modification times.

### Which timestamps the server recognises

`summarize_logs` extracts a leading timestamp with a best-effort regex. The fixture is
built so you can see both outcomes rather than only the happy one:

| Service | Recognised? | Why |
|---|---|---|
| orders-api | **yes**, 1701 of 2169 lines | Logback format is matched; the 468 unmatched lines are stack-trace frames, which have no timestamp of their own |
| payments-gateway | **yes**, 900 of 900 | ISO-8601 is matched |
| batch-worker | **yes**, 500 of 500 | syslog format is matched |
| auth-service | **no** | the line starts with `{`, not a timestamp — the timestamp is a JSON field |
| nginx-edge | **no** | nginx writes `2026/07/26 09:14:02` with slashes; the regex expects dashes |

So `firstTimestamp` and `lastTimestamp` come back `null` for auth and nginx patterns. That is
the documented limitation, not a bug — grouping and counting still work perfectly for them.

## Regenerating

`generate.py` rebuilds the whole directory. Run it after cloning, because **git does not
preserve mtimes**: a fresh clone gives every file the checkout time, which makes the
`modifiedSince` checks below meaningless until you refresh them.

```bash
python3 sample_logs/generate.py sample_logs
```

The seed is fixed, so content is stable; only the timestamps move to be relative to now.

## End-to-end walkthrough

Start the server, then work down the list. Each step is the REST call (easiest to paste) and
the MCP tool it mirrors.

### 1. Confirm what you are talking to

```bash
curl -s localhost:8080/api/server/info | jq
```

`logDirectory` should end in `sample_logs`, `logDirectoryReadable` should be `true`, and
`searchEngine` tells you whether `grep` was found (`grep`) or the Java scanner is in use
(`java`) — on Windows it will be `java`. → MCP: `get_server_info`

### 2. See what is here

```bash
curl -s 'localhost:8080/api/logs/files' | jq -r '.[].path'
```

**8 files** — `nginx.conf` is hidden because it does not match `include-globs`.

```bash
curl -s 'localhost:8080/api/logs/files?allFiles=true' | jq -r '.[].path'
```

**11 files** — `nginx.conf` appears, and so do this `README.md` and `generate.py`, which is a
fair demonstration of what the flag is for. → MCP: `list_log_files`

### 3. Sorting and the time window

```bash
curl -s 'localhost:8080/api/logs/files?sortBy=SIZE' | jq -r '.[] | "\(.sizeBytes)\t\(.path)"'
```

`orders-api/application.log` first, at ~274 KB.

```bash
curl -s 'localhost:8080/api/logs/files?modifiedSince=15m' | jq -r '.[].path'   # 2 files
curl -s 'localhost:8080/api/logs/files?modifiedSince=2h'  | jq -r '.[].path'   # 5 files
curl -s 'localhost:8080/api/logs/files?modifiedSince=1d'  | jq -r '.[].path'   # 7 files
```

The 2-day-old `.gz` only appears without a window. Try `PT15M` and an absolute
`2020-01-01T00:00:00Z` too — all three spellings are accepted. A bad one is a clean 400:

```bash
curl -s 'localhost:8080/api/logs/files?modifiedSince=yesterday' | jq .message
```

### 4. Summarise before you search

```bash
curl -s 'localhost:8080/api/logs/summary?filter=ERROR&maxPatterns=6' | jq
```

Expect roughly **693 matching lines collapsing into 138 distinct patterns**, of which the top
six are:

| count | pattern |
|---|---|
| 248 | `<TS> ERROR [http-nio-<N>-exec-<N>] c.e.orders.OrderService - Order <N> failed for customer <UUID> after <N>ms` |
| 81 | `<N>/<N>/<N> <N>:<N>:<N> [error] <N>#<N>: *<N> upstream timed out …` |
| 60 | `<TS> batch-<N> worker[<N>]: ERROR failed to acquire lock for batch <N> after <N>ms` |
| 53 | `{"@timestamp":"<N>-<N>-<N>T…","level":"ERROR","logger":"auth.TokenVerifier",…}` |
| 52 | `<TS> ERROR […] c.e.orders.InventoryClient - Inventory reservation expired for order <N>` |
| 28 | `<TS> batch-<N> worker[<N>]: ERROR disk write failed: No space left on device (/var/lib/batch)` |

This is the whole point of the tool: 693 error lines that no one would read, reduced to six
rows that name every failure mode on the box. Note the second and fourth rows — the nginx and
JSON lines whose leading timestamps were *not* recognised, so their digits got normalised to
`<N>` along with everything else. Grouping still works; only `firstTimestamp` is `null`.

Then narrow it:

```bash
curl -s 'localhost:8080/api/logs/summary?filter=ERROR&pattern=*.out' | jq '.patterns[0]'
curl -s 'localhost:8080/api/logs/summary?modifiedSince=15m&maxPatterns=5' | jq '.filesScanned, .patterns[].count'
curl -s 'localhost:8080/api/logs/summary' | jq '.linesScanned, .distinctPatterns'
```

The last one has no filter, so it reads all **6117 lines** across the eight log files.
→ MCP: `summarize_logs`

### 5. Follow a pattern back to the real lines

Take `firstPath` and `firstLine` from any pattern above:

```bash
curl -s 'localhost:8080/api/logs/content?path=orders-api/application.log&fromLine=20&maxLines=12'
```

Line 20 is the `Inventory reservation expired` error and lines 21–29 are its Java stack trace.
→ MCP: `read_log_file`

### 6. Search, with context

```bash
curl -s 'localhost:8080/api/logs/search?query=OutOfMemoryError&contextLines=3' | jq
```

Exactly **one hit**, at the end of `orders-api/application.log` — the needle deliberately
planted in a haystack of 2169 lines.

```bash
curl -s 'localhost:8080/api/logs/search?query=Inventory%20reservation%20expired&contextLines=8&maxMatches=2' | jq '.matches[0].after'
```

Full Java stack trace in `after[]`.

```bash
curl -s 'localhost:8080/api/logs/search?query=ERROR.*timeout&regex=true&maxMatches=5' | jq '.engine, .matchCount, .truncated'
```

`truncated` should be `true` — more matches exist than the limit.

```bash
curl -s 'localhost:8080/api/logs/search?query=accepted%20for%20customer&pattern=*.gz&maxMatches=500' \
  | jq '.filesScanned, .matchCount'
```

`1` file scanned, `500` matches (of 513 present — the limit bites, so `truncated` is `true`).
Proves the rotated `.gz` is searched, decompressed on the fly — by `zgrep` where available,
by the Java scanner otherwise. → MCP: `search_logs`

### 7. Tail

```bash
curl -s 'localhost:8080/api/logs/tail?path=payments-gateway/payments.log&lines=20' | jq -r '.lines[]'
```

→ MCP: `tail_log_file`

### 8. Download

```bash
curl -OJ 'localhost:8080/api/logs/download?path=orders-api/application.log.1.gz'
gzip -dc application.log.1.gz | head -3
```

You get a byte-identical copy, still compressed. The MCP equivalent inlines base64 instead:

```bash
curl -s 'localhost:8080/api/logs/download?path=batch-worker/last-run-report.txt'
```

→ MCP: `fetch_log_file`

### 9. Refuse what it should refuse

```bash
curl -s 'localhost:8080/api/logs/tail?path=../../../etc/passwd' | jq .message
curl -s 'localhost:8080/api/logs/tail?path=/etc/passwd'          | jq .message
curl -s 'localhost:8080/api/logs/search?query=x&regex=true&pattern=%5B' | jq .message
```

All three are **400** with a plain message, not 500. The first two are the path resolver
doing its one job. → these are the rules pinned by `LogPathResolverTest`.

### 10. The machine itself

```bash
curl -s localhost:8080/api/system/disk    | jq '.[] | {mount, usedPercent, containsLogDirectory}'
curl -s localhost:8080/api/system/metrics | jq '{cpu: .cpu.usagePercent, mem: .memory.usedPercent}'
curl -s 'localhost:8080/api/system/processes?sortBy=MEMORY&limit=5' | jq -r '.[] | "\(.residentMemoryBytes)\t\(.name)"'
```

Exactly one file system should report `containsLogDirectory: true` — the one holding this
checkout. → MCP: `get_disk_usage`, `get_system_metrics`, `list_processes`

### 11. Through an actual MCP client

Register the server and ask a question that requires chaining tools:

```json
{ "mcpServers": { "fileman-local": { "type": "streamable-http", "url": "http://localhost:8080/mcp" } } }
```

> "Something is wrong with this box. What is failing, and since when?"

A good run calls `get_server_info`, then `summarize_logs` and `get_disk_usage`, and comes back
with the order failures, the nginx upstream timeouts, the batch worker's `No space left on
device` and the single `OutOfMemoryError` — without you naming any file. That is the
end-to-end test that actually matters; the curl commands above only prove the parts work.

## A caveat worth reading

The `No space left on device` lines in `batch-worker/batch.out` are **fiction**. They are
there so `summarize_logs` surfaces something that looks like a real incident. `get_disk_usage`
reports your actual disk and will disagree with them — which is a fair reminder that the logs
tell you what a service *believed*, and the metrics tell you what is *true*.
