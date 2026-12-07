# Rate-Limited LLM Gateway

A small HTTP/1.1 gateway, written in plain Java with no libraries, that meters chat requests before forwarding them to an OpenAI-compatible LLM backend. Each `POST /chat` request is parsed and validated by hand from a raw socket. The gateway then talks to three backend services, each over a different wire protocol: an **RFC 868 Time** server (binary, 4 bytes), a **WHOIS**-style tier lookup (line-based text), and **Redis** (RESP2). It uses their answers to decide whether the caller is under a per-minute rate limit. Requests at or below the limit are forwarded to the LLM, and requests over it get `429 Too Many Requests`.

## What I built vs. what was provided

This was a Network Fundamentals course project. The scaffold supplied the program structure. I implemented the protocol and metering logic.

**I implemented** (all in `Gateway.java`):

- `readRequest` / `readLine`: strict HTTP/1.1 request parsing (exact CRLF framing, a 16 KiB header budget shared across all header lines, case-insensitive header names, rejection of duplicate headers, required and bounded `Content-Length`, and exact-length body reads)
- `serve`: request routing (`404` / `405` with `Allow: POST`), input validation, building the rate-limit key, running the WHOIS and Redis calls **concurrently** with cancellation and interrupt handling, and the limit decision
- `currentWindow`: RFC 868 Time client (decodes a 4-byte unsigned big-endian count of seconds since 1900 into a 60-second window number)
- `lookupTier`: WHOIS client with an 8 KiB response cap, case-insensitive `Tier:` field parsing, and `No such domain` → `DEFAULT` handling
- `increment`: hand-encoded RESP2 `INCR` command plus integer-reply parsing
- `writeResponse`: HTTP response serialization with a byte-accurate `Content-Length`

**Provided by the course scaffold:** `main` (listener and virtual-thread executors), command-line config parsing, `readBackendLine`, `writeSafely`, the 4-argument `writeResponse` overload, the error-handling `catch`/`finally` structure in `serve`, and the entire `FakeLLMClient` class (JSON request building and response parsing for the LLM).

## How it works

```
client ──HTTP/1.1──▶ Gateway
                       │ 1. parse + validate request
                       │ 2. Time server (TCP, 4-byte binary)  → window = seconds/60
                       │ 3. key = usage:<window>:<UserID>
                       │ 4. in parallel:
                       │      ├─ WHOIS (text)  → tier: DEFAULT (3/min) | REGISTERED (10/min)
                       │      └─ Redis (RESP2) → INCR key → attempt #
                       │ 5. attempt > limit ? 429 : forward to LLM → 200
                       ▼
                     fLLM (OpenAI-compatible HTTP)
```

| Status | When |
|---|---|
| `200 OK` | Attempt count ≤ tier limit; body is the LLM's reply |
| `400 Bad Request` | Malformed request line or headers, missing or invalid `X-User-ID`, wrong `Content-Type`, bad `Content-Length`, empty query |
| `404 Not Found` | Path is not `/chat` |
| `405 Method Not Allowed` | Method is not `POST` (includes `Allow: POST`) |
| `429 Too Many Requests` | Attempt count is over the limit |
| `502 Bad Gateway` | Any backend (Time, WHOIS, Redis, LLM) failed or timed out |

## Build & run

Requires **Java 21+** (for virtual threads). There's no build step, because Java runs the single source file directly:

```bash
java Gateway.java --help
java Gateway.java                     # listens on :8080, LLM at http://127.0.0.1:21904/v1/chat/completions
java Gateway.java --port 9000 --model local-eliza --timeout 2
```

The gateway expects these backends on `127.0.0.1`:

| Service | Port |
|---|---|
| Time (RFC 868) | 21037 |
| WHOIS tier lookup | 21043 |
| Redis | 21379 (e.g. `redis-server --port 21379`) |
| OpenAI-compatible LLM | 21904 (configurable with `--server`) |

<!-- TODO: add the exact commands you used to start the Time / WHOIS / fLLM test fixtures -->

Example request:

```bash
curl -i -X POST http://127.0.0.1:8080/chat \
  -H "X-User-ID: alice" \
  -H "Content-Type: text/plain" \
  --data "Hello, how are you?"
```

## Sample output

<!-- TODO: paste a short real terminal run, e.g. four requests from a DEFAULT user showing 200, 200, 200, 429 -->

```
$ java Gateway.java
GATEWAY_READY http://127.0.0.1:8080/chat model=local-eliza
...
```
