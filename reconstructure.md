### 推荐重构顺序
阶段                                   │ 内容                                  │ 产出
────────────────────────────────────────┼───────────────────────────────────────┼───────────────────────────────────────
Phase 1                                │ Spring Boot 骨架 + LLM 调用           │  /api/chat  端点可用
Phase 2                                │ Tool 系统 + Agent 运行时              │ AI 能调用工具
Phase 3                                │ RAG 知识库 + Milvus                   │ 知识检索问答
Phase 4                                │ Neo4j 知识图谱                        │ 图谱增强问答
Phase 5                                │ MCP 集成                              │ 外部工具接入
Phase 6                                │ 多租户 + 用户系统                     │ Spring Security + DB

### 可以复用的组件
• Vue 3 前端：API 接口不变即可直接使用
• Docker Compose 基础设施：Milvus、Neo4j、PostgreSQL、Redis、MinIO 全部复用
• 数据库 schema：表结构观念可参考，但用 JPA/MyBatis 重新建模