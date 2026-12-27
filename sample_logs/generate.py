#!/usr/bin/env python3
"""Generate the sample_logs fixture: five services, five log formats.

Deterministic (fixed seed) so the fixture is stable in git, and every file gets an
explicit mtime so modifiedSince / sortBy=MODIFIED can be exercised straight away.
"""
import gzip
import os
import random
import sys
import uuid
from datetime import datetime, timedelta, timezone

ROOT = sys.argv[1]
NOW = datetime.now(timezone.utc).replace(microsecond=0)
random.seed(20260726)

CUSTOMERS = [str(uuid.UUID(int=random.getrandbits(128), version=4)) for _ in range(40)]
IPS = ["10.0.12.%d" % n for n in range(2, 40)] + ["198.51.100.%d" % n for n in range(3, 20)]
PATHS = ["/api/orders", "/api/orders/%d", "/api/payments", "/api/auth/token", "/healthz", "/metrics"]
AGENTS = ["curl/8.5.0", "Mozilla/5.0", "okhttp/4.12.0", "python-requests/2.32.3"]


def write(rel, lines, minutes_ago, gzipped=False):
    path = os.path.join(ROOT, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    body = "".join(line + "\n" for line in lines)
    if gzipped:
        # mtime=0 keeps the gzip header byte-stable, so regenerating does not churn git.
        with open(path, "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as fh:
            fh.write(body.encode("utf-8"))
    else:
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(body)
    stamp = (NOW - timedelta(minutes=minutes_ago)).timestamp()
    os.utime(path, (stamp, stamp))
    print("%-46s %6d lines  %8d bytes  mtime -%dm" % (rel, len(lines), os.path.getsize(path), minutes_ago))


def logback(ts):
    return ts.strftime("%Y-%m-%d %H:%M:%S,") + "%03d" % random.randint(0, 999)


def iso(ts):
    return ts.strftime("%Y-%m-%dT%H:%M:%S.") + "%03dZ" % random.randint(0, 999)


def syslog(ts):
    return ts.strftime("%b %d %H:%M:%S")


# --------------------------------------------------------------------------------------
# 1. orders-api — Logback pattern layout, plus a rotated .gz. The busiest service, so it
#    is also the largest file and the interesting target for sortBy=SIZE.
# --------------------------------------------------------------------------------------
STACK = [
    "java.lang.IllegalStateException: inventory reservation expired for order %d",
    "\tat com.example.orders.InventoryClient.reserve(InventoryClient.java:118)",
    "\tat com.example.orders.OrderService.place(OrderService.java:64)",
    "\tat com.example.orders.OrderController.create(OrderController.java:41)",
    "\tat java.base/java.lang.reflect.Method.invoke(Method.java:580)",
    "\tat org.springframework.web.method.support.InvocableHandlerMethod.doInvoke(InvocableHandlerMethod.java:255)",
    "\tCaused by: java.net.SocketTimeoutException: Read timed out",
    "\tat java.base/sun.nio.ch.NioSocketImpl.timedRead(NioSocketImpl.java:280)",
    "\t... 34 common frames omitted",
]

lines = []
ts = NOW - timedelta(minutes=95)
order = 4700
for i in range(1700):
    ts += timedelta(seconds=random.randint(1, 4))
    order += 1
    customer = random.choice(CUSTOMERS)
    thread = "http-nio-8080-exec-%d" % random.randint(1, 8)
    roll = random.random()
    if roll < 0.68:
        lines.append("%s INFO  [%s] c.e.orders.OrderService - Order %d accepted for customer %s"
                     % (logback(ts), thread, order, customer))
    elif roll < 0.80:
        lines.append("%s INFO  [%s] c.e.orders.OrderService - Order %d shipped to warehouse %d"
                     % (logback(ts), thread, order, random.randint(1, 4)))
    elif roll < 0.87:
        lines.append("%s WARN  [%s] c.e.orders.OrderRepository - Slow query took %dms on orders"
                     % (logback(ts), thread, random.randint(900, 4500)))
    elif roll < 0.97:
        lines.append("%s ERROR [%s] c.e.orders.OrderService - Order %d failed for customer %s after %dms"
                     % (logback(ts), thread, order, customer, random.randint(5, 900)))
    else:
        lines.append("%s ERROR [%s] c.e.orders.InventoryClient - Inventory reservation expired for order %d"
                     % (logback(ts), thread, order))
        for frame in STACK:
            lines.append(frame % order if "%d" in frame else frame)
lines.append("%s ERROR [http-nio-8080-exec-2] c.e.orders.OrderService - "
             "java.lang.OutOfMemoryError: Java heap space while building shipment manifest" % logback(ts))
write("orders-api/application.log", lines, 3)

lines = []
ts = NOW - timedelta(days=2, hours=6)
order = 3100
for i in range(600):
    ts += timedelta(seconds=random.randint(2, 9))
    order += 1
    if random.random() < 0.85:
        lines.append("%s INFO  [http-nio-8080-exec-%d] c.e.orders.OrderService - Order %d accepted for customer %s"
                     % (logback(ts), random.randint(1, 8), order, random.choice(CUSTOMERS)))
    else:
        lines.append("%s ERROR [http-nio-8080-exec-%d] c.e.orders.OrderService - Order %d failed for customer %s after %dms"
                     % (logback(ts), random.randint(1, 8), order, random.choice(CUSTOMERS), random.randint(5, 900)))
write("orders-api/application.log.1.gz", lines, 60 * 24 * 2, gzipped=True)

# --------------------------------------------------------------------------------------
# 2. payments-gateway — ISO-8601 timestamps with a trailing Z.
# --------------------------------------------------------------------------------------
lines = []
ts = NOW - timedelta(minutes=75)
for i in range(900):
    ts += timedelta(seconds=random.randint(1, 6))
    charge = "ch_%s" % "".join(random.choice("0123456789abcdef") for _ in range(16))
    roll = random.random()
    if roll < 0.70:
        lines.append("%s INFO  payments.StripeClient - Captured charge %s for %d.%02d EUR"
                     % (iso(ts), charge, random.randint(5, 900), random.randint(0, 99)))
    elif roll < 0.86:
        lines.append("%s WARN  payments.StripeClient - Retry %d of 5 for charge %s after %dms"
                     % (iso(ts), random.randint(1, 4), charge, random.randint(200, 3000)))
    elif roll < 0.95:
        lines.append("%s ERROR payments.StripeClient - Gateway timeout for charge %s after %dms"
                     % (iso(ts), charge, random.randint(3000, 9000)))
    else:
        lines.append("%s ERROR payments.LedgerWriter - Duplicate settlement detected for charge %s, ignoring"
                     % (iso(ts), charge))
write("payments-gateway/payments.log", lines, 12)

# --------------------------------------------------------------------------------------
# 3. auth-service — structured JSON lines. Searchable and readable, but the line does not
#    START with a timestamp, so summarize_logs reports firstTimestamp/lastTimestamp as null.
#    That is a deliberate part of the fixture: it shows the limitation honestly.
# --------------------------------------------------------------------------------------
lines = []
ts = NOW - timedelta(minutes=55)
for i in range(700):
    ts += timedelta(seconds=random.randint(1, 5))
    user = random.choice(CUSTOMERS)
    trace = "".join(random.choice("0123456789abcdef") for _ in range(32))
    roll = random.random()
    if roll < 0.72:
        payload = '"level":"INFO","logger":"auth.TokenIssuer","message":"issued token for user %s","ttlSeconds":3600' % user
    elif roll < 0.88:
        payload = '"level":"WARN","logger":"auth.RateLimiter","message":"rate limit hit for user %s","attempts":%d' % (user, random.randint(6, 40))
    elif roll < 0.96:
        payload = '"level":"ERROR","logger":"auth.TokenVerifier","message":"token expired for user %s","expiredSecondsAgo":%d' % (user, random.randint(1, 900))
    else:
        payload = '"level":"ERROR","logger":"auth.LdapClient","message":"LDAP bind failed for user %s","code":49' % user
    lines.append('{"@timestamp":"%s",%s,"traceId":"%s"}' % (iso(ts), payload, trace))
write("auth-service/auth.log", lines, 40)

# --------------------------------------------------------------------------------------
# 4. nginx-edge — combined access log and nginx error log. Neither starts with a timestamp
#    this server recognises, which is realistic and worth seeing.
# --------------------------------------------------------------------------------------
lines = []
ts = NOW - timedelta(minutes=180)
for i in range(1100):
    ts += timedelta(seconds=random.randint(1, 8))
    path = random.choice(PATHS)
    if "%d" in path:
        path = path % random.randint(4700, 6400)
    roll = random.random()
    status = 200 if roll < 0.80 else (500 if roll < 0.92 else random.choice([401, 404, 429, 502]))
    lines.append('%s - - [%s] "%s %s HTTP/1.1" %d %d "-" "%s"'
                 % (random.choice(IPS), ts.strftime("%d/%b/%Y:%H:%M:%S +0000"),
                    random.choice(["GET", "POST"]), path, status, random.randint(120, 9000),
                    random.choice(AGENTS)))
write("nginx-edge/access.log", lines, 90)

lines = []
ts = NOW - timedelta(minutes=180)
for i in range(140):
    ts += timedelta(seconds=random.randint(20, 140))
    roll = random.random()
    if roll < 0.6:
        lines.append('%s [error] %d#0: *%d upstream timed out (110: Connection timed out) while reading response '
                     'header from upstream, client: %s, server: edge, request: "GET /api/orders HTTP/1.1", '
                     'upstream: "http://10.0.12.11:8080/api/orders"'
                     % (ts.strftime("%Y/%m/%d %H:%M:%S"), random.randint(1200, 1260), random.randint(1000, 9999),
                        random.choice(IPS)))
    elif roll < 0.85:
        lines.append('%s [warn] %d#0: *%d an upstream response is buffered to a temporary file /var/cache/nginx/%d'
                     % (ts.strftime("%Y/%m/%d %H:%M:%S"), random.randint(1200, 1260), random.randint(1000, 9999),
                        random.randint(100000, 999999)))
    else:
        lines.append('%s [error] %d#0: *%d no live upstreams while connecting to upstream, client: %s'
                     % (ts.strftime("%Y/%m/%d %H:%M:%S"), random.randint(1200, 1260), random.randint(1000, 9999),
                        random.choice(IPS)))
write("nginx-edge/error.log", lines, 95)

write("nginx-edge/nginx.conf", [
    "# Not a log file: it does not match fileman.logs.include-globs, so list_log_files",
    "# hides it until you pass allFiles=true.",
    "worker_processes auto;",
    "events { worker_connections 1024; }",
    "http {",
    "    upstream orders { server 10.0.12.11:8080; }",
    "    server {",
    "        listen 443 ssl;",
    "        location /api/orders { proxy_pass http://orders; proxy_read_timeout 5s; }",
    "    }",
    "}",
], 60 * 24 * 30)

# --------------------------------------------------------------------------------------
# 5. batch-worker — syslog format, and a .out plus a .txt to exercise the other two
#    configured extensions.
# --------------------------------------------------------------------------------------
lines = []
ts = NOW - timedelta(hours=7)
for i in range(500):
    ts += timedelta(seconds=random.randint(5, 30))
    pid = random.randint(4000, 4100)
    roll = random.random()
    if roll < 0.62:
        lines.append("%s batch-01 worker[%d]: INFO processed batch %d in %dms"
                     % (syslog(ts), pid, random.randint(900, 1400), random.randint(120, 2600)))
    elif roll < 0.82:
        lines.append("%s batch-01 worker[%d]: WARN queue depth %d exceeds threshold 10000"
                     % (syslog(ts), pid, random.randint(10001, 40000)))
    elif roll < 0.94:
        lines.append("%s batch-01 worker[%d]: ERROR failed to acquire lock for batch %d after %dms"
                     % (syslog(ts), pid, random.randint(900, 1400), random.randint(5000, 30000)))
    else:
        lines.append("%s batch-01 worker[%d]: ERROR disk write failed: No space left on device (/var/lib/batch)"
                     % (syslog(ts), pid))
write("batch-worker/batch.out", lines, 60 * 5)

write("batch-worker/last-run-report.txt", [
    "Batch run report",
    "================",
    "started   : %s" % (NOW - timedelta(hours=7)).isoformat(),
    "finished  : %s" % (NOW - timedelta(hours=5)).isoformat(),
    "batches   : 500",
    "succeeded : 441",
    "failed    : 59",
    "note      : ERROR disk write failed: No space left on device (/var/lib/batch)",
], 60 * 5)

print("\ndone")
