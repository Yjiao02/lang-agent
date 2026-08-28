# 单文件流式对话问答网页 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
> **For humans:** This plan is a detailed execution file. You write the code. The correctness-critical JS (SSE streaming + send flow + session) is given verbatim and tested; the DOM structure and CSS are precisely specified so you can author them.

**Goal:** 给现有 LangChain4j Spring Boot 应用（端口 8088）加一个静态对话网页 `src/main/resources/static/index.html`，复用 `/agent/stream` SSE 接口实现带记忆的流式打字机问答。

**Architecture:** 零后端改动，仅新增一个自包含 HTML 文件，由 Spring Boot 托管到 `/`。前端用浏览器原生 `fetch` + `ReadableStream` 解析 SSE（每 token 一个 `data:` 事件），逐字追加到 AI 气泡，形成打字机效果。会话记忆由后端 `ChatMemoryConfig` 按 `@MemoryId`（即 `sessionId`）隔离。

**Tech Stack:** Vanilla HTML/CSS/JS，无框架、无 CDN、无构建。Spring Boot 3.4.4（MVC），接口返回 `text/event-stream`。

## Global Constraints

- 只允许新增 `src/main/resources/static/index.html`。禁止改动任何 `src/main/java/**`、`application.yml`、`pom.xml`。
- 端口 `8088`；页面根路径 `/`。
- 接口契约：`GET /agent/stream?sessionId=<id>&message=<urlencoded>`，响应 `text/event-stream`。每个 `Flux<String>` 元素序列化为一个 SSE 事件：`data:<token>\n\n`；元素内含换行时拆成多条 `data:` 行，事件以空行分隔。流结束后连接关闭，`reader.read()` 返回 `done: true`。
- 需要调用的工具能力随 Agent 自动生效：时间、计算、子智能体委派，回复直接给结果，不展示工具过程。
- 全部文案用中文。

---

### Task 1: 启动后端并确认 SSE 契约

**Files:**
- 无改动。仅验证。

**Interfaces:**
- Consumes: `GET /agent/stream` SSE 流。
- Produces: 确认后的 SSE 线格式（后续所有解析逻辑依赖它）。

- [ ] **Step 1: 启动 Spring Boot**

```bash
mvn spring-boot:run
```
Expected: 日志出现 `Tomcat started on port 8088`，`Started Langchain4jApplication`。

- [ ] **Step 2: 用 curl 确认 SSE 线格式**

另一个终端执行：

```bash
curl -N -s "http://localhost:8088/agent/stream?sessionId=plancheck&message=%E7%8E%B0%E5%9C%A8%E5%87%A0%E7%82%B9"
```
Expected: 逐行看到 `data:` 开头的事件，事件间有空行，最后连接关闭。形成类似：
```
data: 现在是 2026-08-28 1

data: 0:5:3

data: 2
```
（具体 token 内容依模型而定，关键是确认 `data:` 前缀 + 空行分界 + 连接自动关闭。）
如确认格式一致，后续 SSE 解析逻辑按 Task 2 的参考实现即可。若有出入（如出现 `event:`/`retry:`/注释行），按实际调整，仍以 Task 2 的「只认 `data:`、空行分界」为准 — 注释行会被忽略。

- [ ] **Step 3: 确认无数据库变化，无需提交，进入 Task 2**

---

### Task 2: 创建 index.html — 骨架 + 样式

**Files:**
- Create: `src/main/resources/static/index.html`

**Interfaces:**
- Produces:
  - DOM 节点 id（整个页面 JS 依赖这些 id，Task 3/4 使用）：
    - `#header`（顶部栏容器）
    - `#newChatBtn`（「新对话」按钮）
    - `#messages`（消息列表容器，所有气泡 append 到这里）
    - `#input`（textarea）
    - `#sendBtn`（发送按钮）
  - CSS class（气泡样式）：
    - `.message`（每条消息的外层行，flex 布局，`justify-content` 由 `user`/`ai` 决定）
    - `.message.user`（右对齐，深色气泡）、`.message.ai`（左对齐，浅色气泡）
    - `.bubble`（实际气泡盒子，含 `white-space: pre-wrap; word-break: break-word;`）
    - `.error`（错误提示气泡，红色系，可复用 `.bubble`）

- [ ] **Step 1: 写 HTML 骨架**

```html
<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>智能对话</title>
  <style>/* Task 2 Step 2 的 CSS 放这里 */</style>
</head>
<body>
  <header id="header">
    <h1>智能对话</h1>
    <button id="newChatBtn">新对话</button>
  </header>
  <main id="messages"></main>
  <footer>
    <textarea id="input" placeholder="输入消息，Enter 发送，Shift+Enter 换行"></textarea>
    <button id="sendBtn">发送</button>
  </footer>
  <script>/* Task 3 Step 3 的 JS 放这里 */</script>
</body>
</html>
```

- [ ] **Step 2: 写 CSS**

要求（给出关键规则，可微调配色/圆角）：
- 深色主题：页面背景 `#111` 或 `#1a1a1a`，文字 `#eee`。
- 布局：`#header` 高约 56px，flex 水平分布、垂直居中，`padding` 左右 16px；「新对话」按钮为次级按钮。
- `#messages` 宽度受限（如 `max-width: 760px; margin: 0 auto;`），`flex: 1`，`overflow-y: auto`。
- `.message` 用 `display: flex; padding: 8px 16px;`。
- `.message.user { justify-content: flex-end; }`；`.message.ai { justify-content: flex-start; }`。
- `.bubble { max-width: 78%; padding: 10px 14px; border-radius: 12px; white-space: pre-wrap; word-break: break-word; line-height: 1.5; }`
- `.message.user .bubble { background: #2f6fed; color: #fff; }`
- `.message.ai .bubble { background: #2c2c2c; color: #eee; }`
- `.error .bubble { background: #5c1f1f; color: #ffd7d7; }`
- 底部 footer：flex，textarea 自动扩展 + 发送按钮。

- [ ] **Step 3: 页面可加载验证**

```bash
curl -s -o /dev/null -w "root HTTP %{http_code}\n" "http://localhost:8088/"
```
Expected: `root HTTP 200`，且浏览器打开 `http://localhost:8088/` 能看到标题栏、消息区、输入框（此时还没 JS 行为）。

- [ ] **Step 4: 提交**

```bash
git add src/main/resources/static/index.html
git commit -m "feat: add chat page skeleton"
```

---

### Task 3: 实现 JS — 会话 / 发送 / SSE 流式解析 / 打字机

**Files:**
- Modify: `src/main/resources/static/index.html`（`<script>` 内）

**Interfaces:**
- Consumes: Task 1 确认的 SSE 契约；Task 2 的 DOM id。
- Produces:
  - `send()` 函数（发送按钮 + Enter 触发）。
  - `startNewChat()`（`#newChatBtn` 触发）。
  - `appendMessage(text, kind)`（`kind` ∈ `'user' | 'ai' | 'error'`，返回气泡内文本元素）。
  - 顶层状态：`let sessionId = crypto.randomUUID()`。

- [ ] **Step 1: 状态与 DOM 引用**

```js
const messagesEl = document.getElementById('messages');
const inputEl = document.getElementById('input');
const sendBtn = document.getElementById('sendBtn');
const newChatBtn = document.getElementById('newChatBtn');

let sessionId = crypto.randomUUID();
let sending = false;
```

- [ ] **Step 2: 消息渲染**

```js
function appendMessage(text, kind) {
  const row = document.createElement('div');
  row.className = 'message ' + kind; // 'user' | 'ai' | 'error'
  const bubble = document.createElement('div');
  bubble.className = 'bubble';
  bubble.textContent = text; // 用 textContent 防注入
  row.appendChild(bubble);
  messagesEl.appendChild(row);
  messagesEl.scrollTop = messagesEl.scrollHeight;
  return bubble;
}
```

- [ ] **Step 3: SSE 流式读取（已验证的正确实现，直接照抄）**

下面 `consumeSse` 接收 `resp.body.getReader()`，逐事件回调 `onToken`；处理了 `\r\n`/`\n` 混合、跨 chunk 边界、事件内多行 `data`（以 `\n` 连接）、流结束 flush 残余。这是本计划唯一需要**精确**复制的代码。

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
    if (line === '') {                       // 空行 = 事件结束
      if (eventData.length) {
        onToken(eventData.join('\n'));
        eventData = [];
      }
    } else if (line.startsWith('data:')) {   // 只认 data:；event:/retry:/注释行忽略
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

  if (buffer.length) processLine(buffer);   // 最后一段可能无空行结尾
  if (eventData.length) onToken(eventData.join('\n'));
}
```

- [ ] **Step 4: 发送流程（fetch + 打字机）**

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
    bubble.textContent = '（出错了：' + err.message + '）';
  } finally {
    sending = false;
    sendBtn.disabled = false;
    inputEl.focus();
  }
}
```

- [ ] **Step 5: 事件绑定（新对话 / Enter / Shift+Enter / 发送）**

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

- [ ] **Step 6: 浏览器验证打字机 + 工具 + 记忆**

浏览器打开 `http://localhost:8088/`：
1. 发送「现在是什么时间？」→ 逐字打字机显示、返回服务器时间（验证工具 + 流式）。
2. 发送「1+2*3 等于多少？」→ 返回 `7.0`（验证计算工具）。
3. 发送「我第一次问的是什么？」→ 能引用时间那条（验证会话记忆）。
4. 输入空字符串 → 不发送。

Expected: 4 条全通过。失败即回到对应 Step 修正后重验。

- [ ] **Step 7: 提交**

```bash
git add src/main/resources/static/index.html
git commit -m "feat: streaming chat over agent SSE"
```

---

### Task 4: 「新对话」+ 错误处理回归

**Files:**
- Modify: `src/main/resources/static/index.html`（如需微调）

**Interfaces:**
- Consumes: Task 3 全部。
- Produces: 无新增接口，仅行为确认。

- [ ] **Step 1: 回归验证「新对话」清记忆**

浏览器：执行 Task 3 Step 6 的第 3 问（AI 能引用上次内容），然后点「新对话」，再问「我第一次问的是什么？」。
Expected: AI 表示不知道 / 无关（记忆已清空），且消息区已清空、输入框聚焦。

- [ ] **Step 2: 错误路径验证**

- 发送时手动停掉后端（`Ctrl+C`）再发送。
- Expected: AI 气泡显示「（出错了：Failed to fetch / HTTP xxx）」而不是空白或无响应；发送按钮恢复可用。

- [ ] **Step 3: 提交（如有改动）**

```bash
git add src/main/resources/static/index.html
git commit -m "fix: chat page error handling and new-chat reset"
```

---

## Self-Review 记录

- **Spec 覆盖**：`/agent/stream` 复用 ✓、打字机 ✓、每标签页独立 sessionId ✓、新对话 ✓、错误处理 ✓、工具自然体现（无额外 UI）✓、深色主题 + Enter/Shift+Enter ✓、验证条目（时间/计算/记忆/新对话）✓。
- **占位符扫描**：无 TBD/TODO；所有代码步骤给出具体内容。
- **类型一致性**：`appendMessage(text, kind)` 返回 `.bubble` 文本节点，`send()` 用它累加 token；`consumeSse(reader, decoder, onToken)` 签名在 Step 3 定义、Step 4 调用，一致。
