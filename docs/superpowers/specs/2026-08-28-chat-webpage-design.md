# Single-File Streaming Chat Webpage — Design

Date: 2026-08-28
Status: Under review

## Goal

Add a static chat webpage to the existing LangChain4j Spring Boot app (port `8088`), implementing simple streaming Q&A. Reuse the existing backend endpoints; **zero backend changes**.

## Non-goals

- No authentication / multi-user.
- No RAG, knowledge graph, or MCP (later phases per the project's restructure doc).
- No changes to any Java code or existing endpoints.

## Architecture

- One new file: `src/main/resources/static/index.html`, with inline CSS + JS.
- Spring Boot serves `static/index.html` at the root path `/`.
- Reuse existing endpoint: `GET /agent/stream?sessionId=&message=` (SSE, `text/event-stream`).
  - Backed by `AgentAssistant.chatStream(@MemoryId sessionId, @UserMessage message)`.
  - `@MemoryId` + `ChatMemoryConfig` (`MessageWindowChatMemory`, up to 20 messages) provides per-`sessionId` conversation memory.
  - Agent tools work automatically: time (`getCurrentTime`), calculation (`calculate`), subagent delegation (`subagent`). Tool calls are not narrated; replies give the result directly.

## Data flow

1. On page load: `crypto.randomUUID()` generates `sessionId`, stored in a JS runtime variable. All messages in the same tab reuse it, keeping context continuous.
2. User sends: `fetch('/agent/stream?sessionId=' + id + '&message=' + encodeURIComponent(text))`.
3. The backend `Flux<String>` outputs one token per SSE `data:` event.
4. The frontend parses the SSE stream with `Response.body.getReader()` + `TextDecoder`. Parsing rules: read line by line, accumulate `data:` lines; an event ends at a blank line; join multiple `data:` lines within an event with `\n` as that step's token; a blank line followed by a new `data:` starts the next token. Each token is appended to the current AI bubble for the typewriter effect.
5. End-of-stream signal = the underlying reader returns `done` (the backend `Flux` closes the connection on completion) or the connection aborts abnormally; then the reply finishes and the input/button are re-enabled.
6. "New Chat" button: generate a new `sessionId`, clear the message list and input. The backend's old session memory is naturally evicted by in-memory policy (`InMemoryChatMemoryStore`, non-persistent).

## UI

- Top title bar + "New Chat" button.
- Middle message list:
  - User messages: right-aligned bubble (dark).
  - AI messages: left-aligned bubble (light).
- Bottom input (textarea) + send button.
  - `Enter` sends; `Shift+Enter` inserts a newline.
- Clean dark theme, no external frameworks / CDN dependencies.
- All UI copy in English.

## Error handling

- Non-2xx fetch or network error → show an error message inside the current AI bubble; do not silently swallow.
- Empty input does not send.
- Disable the send button while sending to prevent duplicate submits.
- Parsing exceptions follow the same error path.

## Session memory notes

- Memory is stored in backend memory keyed by `sessionId` (`MessageWindowChatMemory`, window of 20).
- A browser refresh regenerates the `sessionId` via `randomUUID()`, so context is not persisted across reloads in this page. Explicitly clicking "New Chat" clears it.
- Restarting the service loses in-memory memory (existing backend behavior, not addressed here).

## Verification

1. `mvn spring-boot:run` (port `8088`).
2. Open `http://localhost:8088/` in a browser.
3. Send "What time is it now?", confirm a typewriter effect and a server-time reply (verifies tool usage).
4. Send "What is 1+2*3?", confirm `7.0` (verifies the calculation tool).
5. Send "What was my first question?", confirm it can reference the earlier content (verifies session memory).
6. Click "New Chat" and repeat item 5, confirm memory was cleared.
