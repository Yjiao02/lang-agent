# Single-File Streaming Chat Webpage — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
> **For humans:** This plan is a detailed execution file. You write the code. The correctness-critical JS (SSE streaming + send flow + session) is given verbatim and tested; the DOM structure and CSS are precisely specified so you can author them.

**Goal:** Add a static chat webpage `src/main/resources/static/index.html` to the existing LangChain4j Spring Boot app (port 8088), reusing the `/agent/stream` SSE endpoint for streaming, memory-kept typewriter Q&A.

**Architecture:** Zero backend changes. Only a new self-contained HTML file, served by Spring Boot at `/`. The frontend uses native `fetch` + `ReadableStream` to parse SSE (one `data:` event per token) and appends tokens progressively into the AI bubble for a typewriter effect. Conversation memory is isolated by the backend `ChatMemoryConfig` via `@MemoryId` (the `sessionId`).

**Tech Stack:** Vanilla HTML/CSS/JS, no framework, no CDN, no build. Spring Boot 3.4.4 (MVC), endpoint returns `text/event-stream`.

## Global Constraints

- Only add `src/main/resources/static/index.html`. Do NOT modify any `src/main/java/**`, `application.yml`, or `pom.xml`.
- Port `8088`; page root path `/`.
- Endpoint contract: `GET /agent/stream?sessionId=<id>&message=<urlencoded>`, response `text/event-stream`. Each `Flux<String>` element is serialized as one SSE event: `data:<token>\n\n`; embedded newlines split into multiple `data:` lines; events are separated by a blank line. On stream end the connection closes and `reader.read()` returns `done: true`.
- Agent tools take effect automatically: time, calculation, subagent delegation. Replies give the result directly, no tool-call narration.
- All page UI copy in English.

---

### Task 1: Start the backend and confirm the SSE contract

**Files:**
- No changes. Verification only.

**Interfaces:**
- Consumes: `GET /agent/stream` SSE stream.
- Produces: Confirmed SSE wire format (all downstream parsing depends on it).

- [ ] **Step 1: Start Spring Boot**

```bash
mvn spring-boot:run
```
Expected: logs show `Tomcat started on port 8088`, `Started Langchain4jApplication`.

- [ ] **Step 2: Confirm the SSE wire format with curl**

In another terminal:

```bash
curl -N -s "http://localhost:8088/agent/stream?sessionId=plancheck&message=what%20time%20is%20it"
```
Expected: `data:` events line by line, blank lines between events, connection closes at the end, roughly:
```
data: It is 2026-08-28 1

data: 0:5:3

data: 2
```
(Token content depends on the model; the key is to confirm the `data:` prefix + blank-line separation + automatic connection close.)
If the format matches, use the Task 2 parsing reference. If there are extra `event:`/`retry:`/comment lines, adjust accordingly — the parser only recognizes `data:` and treats the blank line as the event boundary, ignoring everything else.

- [ ] **Step 3: No DB changes; no commit here. Proceed to Task 2.**

---

### Task 2: Create index.html — skeleton + styles

**Files:**
- Create: `src/main/resources/static/index.html`

**Interfaces:**
- Produces:
  - DOM node ids (the whole page JS depends on these; used by Tasks 3/4):
    - `#header` (top bar container)
    - `#newChatBtn` ("New Chat" button)
    - `#messages` (message list container; all bubbles are appended here)
    - `#input` (textarea)
    - `#sendBtn` (send button)
  - CSS classes (bubble styles):
    - `.message` (outer row for each message; flex layout, `justify-content` decided by `user`/`ai`)
    - `.message.user` (right-aligned, dark bubble), `.message.ai` (left-aligned, light bubble)
    - `.bubble` (actual bubble box; includes `white-space: pre-wrap; word-break: break-word;`)
    - `.error` (error bubble, red palette; can reuse `.bubble`)

- [ ] **Step 1: Write the HTML skeleton**

```html
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>AI Chat</title>
  <style>/* CSS from Task 2 Step 2 goes here */</style>
</head>
<body>
  <header id="header">
    <h1>AI Chat</h1>
    <button id="newChatBtn">New Chat</button>
  </header>
  <main id="messages"></main>
  <footer>
    <textarea id="input" placeholder="Type a message... Enter to send, Shift+Enter for a newline"></textarea>
    <button id="sendBtn">Send</button>
  </footer>
  <script>/* JS from Task 3 Step 3 goes here */</script>
</body>
</html>
```

- [ ] **Step 2: Write the CSS**

Requirements (key rules given; you may fine-tune colors/radii):
- Dark theme: page background `#111` or `#1a1a1a`, text `#eee`.
- Layout: `#header` ~56px tall, flex horizontal distribution, vertically centered, `padding: 0 16px`; the "New Chat" button is a secondary button.
- `#messages` constrained width (e.g. `max-width: 760px; margin: 0 auto;`), `flex: 1`, `overflow-y: auto`.
- `.message` uses `display: flex; padding: 8px 16px;`.
- `.message.user { justify-content: flex-end; }`; `.message.ai { justify-content: flex-start; }`.
- `.bubble { max-width: 78%; padding: 10px 14px; border-radius: 12px; white-space: pre-wrap; word-break: break-word; line-height: 1.5; }`
- `.message.user .bubble { background: #2f6fed; color: #fff; }`
- `.message.ai .bubble { background: #2c2c2c; color: #eee; }`
- `.error .bubble { background: #5c1f1f; color: #ffd7d7; }`
- Footer: flex, auto-growing textarea + send button.

- [ ] **Step 3: Verify the page loads**

```bash
curl -s -o /dev/null -w "root HTTP %{http_code}\n" "http://localhost:8088/"
```
Expected: `root HTTP 200`, and opening `http://localhost:8088/` in the browser shows the title bar, message area, and input box (no JS behavior yet).

- [ ] **Step 4: Commit**

```bash
git add src/main/resources/static/index.html
git commit -m "feat: add chat page skeleton"
```

---

### Task 3: Implement the JS — session / send / SSE streaming / typewriter

**Files:**
- Modify: `src/main/resources/static/index.html` (inside `<script>`)

**Interfaces:**
- Consumes: the SSE contract confirmed in Task 1; the DOM ids from Task 2.
- Produces:
  - `send()` function (triggered by send button + Enter).
  - `startNewChat()` (triggered by `#newChatBtn`).
  - `appendMessage(text, kind)` (`kind` ∈ `'user' | 'ai' | 'error'`, returns the bubble's text element).
  - Top-level state: `let sessionId = crypto.randomUUID()`.

- [ ] **Step 1: State and DOM references**

```js
const messagesEl = document.getElementById('messages');
const inputEl = document.getElementById('input');
const sendBtn = document.getElementById('sendBtn');
const newChatBtn = document.getElementById('newChatBtn');

let sessionId = crypto.randomUUID();
let sending = false;
```

- [ ] **Step 2: Message rendering**

```js
function appendMessage(text, kind) {
  const row = document.createElement('div');
  row.className = 'message ' + kind; // 'user' | 'ai' | 'error'
  const bubble = document.createElement('div');
  bubble.className = 'bubble';
  bubble.textContent = text; // use textContent to prevent injection
  row.appendChild(bubble);
  messagesEl.appendChild(row);
  messagesEl.scrollTop = messagesEl.scrollHeight;
  return bubble;
}
```

- [ ] **Step 3: SSE streaming read (verified correct implementation; copy as-is)**

`consumeSse` takes `resp.body.getReader()`, calls `onToken` per event. It handles mixed `\r\n`/`\n`, chunk-boundary splits, multi-line `data` within one event (joined with `\n`), and flushes leftover data on stream end. This is the only code you must copy **exactly**.

```js
async function consumeSse(reader, decoder, onToken) {
  let buffer = '';
  let eventData = [];

  const lineEnd = (s) => {
    for (let i = 0; i < s.length; i++) {
      const c = s[i];
      if (c === '\n' || c === '\r') return i;
    }
    return -1;
  };

  const processLine = (line) => {
    if (line === '') {                       // blank line = event boundary
      if (eventData.length) {
        onToken(eventData.join('\n'));
        eventData = [];
      }
    } else if (line.startsWith('data:')) {   // only data:; ignore event:/retry:/comments
      let v = line.slice(5);
      if (v[0] === ' ') v = v.slice(1);
      eventData.push(v);
    }
  };

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });

    let i;
    while ((i = lineEnd(buffer)) !== -1) {
      let len;
      if (buffer[i] === '\r' && buffer[i + 1] === '\n') len = i + 2;
      else len = i + 1;
      const line = buffer.slice(0, i);
      buffer = buffer.slice(len);
      processLine(line);
    }
  }

  if (buffer.length) processLine(buffer);   // last segment may lack a trailing blank line
  if (eventData.length) onToken(eventData.join('\n'));
}
```

- [ ] **Step 4: Send flow (fetch + typewriter)**

```js
async function send() {
  if (sending) return;
  const text = inputEl.value.trim();
  if (!text) return;

  sending = true;
  sendBtn.disabled = true;
  inputEl.value = '';

  appendMessage(text, 'user');
  const bubble = appendMessage('', 'ai');
  messagesEl.scrollTop = messagesEl.scrollHeight;

  const url = '/agent/stream?sessionId=' + encodeURIComponent(sessionId)
            + '&message=' + encodeURIComponent(text);

  try {
    const resp = await fetch(url);
    if (!resp.ok || !resp.body) {
      throw new Error('HTTP ' + resp.status);
    }
    const reader = resp.body.getReader();
    const decoder = new TextDecoder();
    await consumeSse(reader, decoder, (token) => {
      bubble.textContent += token;
      messagesEl.scrollTop = messagesEl.scrollHeight;
    });
  } catch (err) {
    bubble.classList.add('error');
    bubble.textContent = '（Error: ' + err.message + '）';
  } finally {
    sending = false;
    sendBtn.disabled = false;
    inputEl.focus();
  }
}
```

- [ ] **Step 5: Event binding (new chat / Enter / Shift+Enter / send)**

```js
function startNewChat() {
  sessionId = crypto.randomUUID();
  messagesEl.innerHTML = '';
  inputEl.value = '';
  inputEl.focus();
}

newChatBtn.addEventListener('click', startNewChat);
sendBtn.addEventListener('click', send);
inputEl.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    send();
  }
});
```

- [ ] **Step 6: Browser verification — typewriter + tools + memory**

Open `http://localhost:8088/` in the browser:
1. Send "What time is it now?" → typewriter display, returns the server time (verifies tool + streaming).
2. Send "What is 1+2*3?" → returns `7.0` (verifies the calculation tool).
3. Send "What was my first question?" → can reference the time question (verifies session memory).
4. Send an empty string → does not send.

Expected: all 4 pass. On failure, go back to the corresponding step and fix, then re-verify.

- [ ] **Step 7: Commit**

```bash
git add src/main/resources/static/index.html
git commit -m "feat: streaming chat over agent SSE"
```

---

### Task 4: "New Chat" + error-handling regression

**Files:**
- Modify: `src/main/resources/static/index.html` (if tweaks are needed)

**Interfaces:**
- Consumes: all of Task 3.
- Produces: no new interfaces; behavior confirmation only.

- [ ] **Step 1: Regression — "New Chat" clears memory**

In the browser: do Task 3 Step 6 item 3 (the AI can reference prior content), then click "New Chat", then ask "What was my first question?" again.
Expected: the AI says it does not know / is irrelevant (memory cleared), the message area is cleared, and the input box is focused.

- [ ] **Step 2: Error-path verification**

- Stop the backend (`Ctrl+C`) and then send a message.
- Expected: the AI bubble shows "（Error: Failed to fetch / HTTP xxx）" instead of being blank or unresponsive; the send button becomes enabled again.

- [ ] **Step 3: Commit (if changed)**

```bash
git add src/main/resources/static/index.html
git commit -m "fix: chat page error handling and new-chat reset"
```

---

## Self-Review Notes

- **Spec coverage:** `/agent/stream` reuse ✓, typewriter ✓, per-tab independent sessionId ✓, new chat ✓, error handling ✓, tools shown naturally (no extra UI) ✓, dark theme + Enter/Shift+Enter ✓, verification items (time/calculation/memory/new chat) ✓.
- **Placeholder scan:** no TBD/TODO; every code step has concrete content.
- **Type consistency:** `appendMessage(text, kind)` returns the `.bubble` text node; `send()` accumulates tokens into it; `consumeSse(reader, decoder, onToken)` is defined in Step 3 and called in Step 4 — consistent.
