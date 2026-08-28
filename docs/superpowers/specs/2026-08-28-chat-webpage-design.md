# 单文件流式对话问答网页 — 设计文档

日期：2026-08-28
状态：待评审

## 目标

给现有 LangChain4j + Spring Boot 应用（端口 `8088`）添加一个静态对话网页，实现简单的流式问答。复用已有后端接口，**零后端改动**。

## 非目标

- 不实现认证 / 多用户。
- 不实现 RAG、知识图谱、MCP（属重构文档后续阶段）。
- 不改动任何 Java 代码或现有接口。

## 架构

- 新增唯一文件：`src/main/resources/static/index.html`，内联 CSS + JS。
- Spring Boot 会自动把 `static/` 下的 `index.html` 托管到根路径 `/`。
- 复用已有接口：`GET /agent/stream?sessionId=&message=`（SSE，`text/event-stream`）。
  - 该接口由 `AgentAssistant.chatStream(@MemoryId sessionId, @UserMessage message)` 支撑。
  - `@MemoryId` + `ChatMemoryConfig`（`MessageWindowChatMemory`，最多 20 条）提供按 `sessionId` 隔离的对话记忆。
  - Agent 自动具备工具能力：时间（`getCurrentTime`）、计算（`calculate`）、子智能体委派（`subagent`）。工具调用过程不展示，回复直接给出结果。

## 数据流

1. 页面加载：`crypto.randomUUID()` 生成 `sessionId`，存入 JS 运行时变量。同标签页内所有消息复用该 id，保证上下文连续。
2. 用户发送：`fetch('/agent/stream?sessionId=' + id + '&message=' + encodeURIComponent(text))`。
3. 后端 `Flux<String>` 逐 token 以 SSE `data:` 事件输出。
4. 前端用 `Response.body.getReader()` + `TextDecoder` 解析 SSE 流。解析规则：逐行读取，累积 `data:` 前缀的行；一个事件以空行结尾，把该事件内多行 `data` 用 `\n` 连接作为该步 token；空行后收到的新 `data` 视为下一 token。每个 token 追加到当前 AI 气泡，形成打字机效果。
5. 流结束信号 = 底层 reader 返回 `done`（后端 `Flux` 完成时关闭连接）或连接异常中断；此时结束该条回复、复原输入框、恢复发送按钮。
6. 「新对话」按钮：生成新 `sessionId`、清空消息列表与输入框。后端旧会话记忆随内存策略自然淘汰（`InMemoryChatMemoryStore`，非持久化）。

## UI

- 顶部标题栏 + 「新对话」按钮。
- 中间消息列表：
  - 用户消息：右侧气泡（深色）。
  - AI 消息：左侧气泡（浅色）。
- 底部输入框（textarea）+ 发送按钮。
  - `Enter` 发送；`Shift+Enter` 换行。
- 简洁深色主题，无外部框架 / CDN 依赖。

## 错误处理

- `fetch` 非 2xx 或网络错误 → 在当前 AI 气泡内显示错误提示，不静默吞掉。
- 空输入不发送。
- 发送进行中禁用发送按钮，防止重复提交。
- 流式解析中出现异常同样走错误提示路径。

## 会话记忆说明

- 记忆按 `sessionId` 存于后端内存（`MessageWindowChatMemory`，窗口 20 条）。
- 浏览器刷新后若沿用同一 `sessionId` 仍可续聊；本页会保留 JS 中的 `sessionId` 仅在页面关闭前有效（刷新会重新 `randomUUID`），点「新对话」才显式清空。
- 服务重启后内存记忆丢失（属既有后端行为，非本设计解决）。

## 验证

1. `mvn spring-boot:run` 启动（端口 `8088`）。
2. 浏览器打开 `http://localhost:8088/`。
3. 发送「现在是什么时间？」，确认打字机效果且返回服务器时间（验证工具调用）。
4. 发送「1+2*3 等于多少？」，确认返回 `7.0`（验证计算工具）。
5. 发送「我刚才问的第一个问题是什么？」，确认能引用上一条内容（验证会话记忆）。
6. 点击「新对话」后重复第 5 问，确认记忆已清空。
