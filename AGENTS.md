# Local AI Agent 项目指引

## 当前结构

- backend：Java 17、Spring Boot 3.3.5、Spring AI MCP 1.0.0，127.0.0.1:5000。
- frontend：Vue 3、Vite、Element Plus，127.0.0.1:3000。
- router-layer：Express，127.0.0.1:5002，兼容 /api/agent 并转发 /api/assistant。
- 模型：Ollama / qwen3:1.7b、Q4_K_M、4096 上下文、think=false。默认不启动其他模型或 llama.cpp。
- 可通过私有 `.local/model-providers.json` 分别配置聊天、影视研究与向量的 OLLAMA / OpenAI 兼容 API；默认仍本地，外部启用须明确配置且保留只读工具边界。操作说明见 `docs/model-providers.md`。
- scripts：Windows 本机环境检测、后台启动、健康检查、实例/PID/启动时间校验与排空退出握手。
- .local/environment.json：不进 Git 的本机软件、模型与缓存路径。

仓库可移动。通用配置不要硬编码某台电脑的盘符、用户目录或软件安装目录；运行时用启动脚本和环境变量提供路径。

## 助手流程

Vue 发送 message、history 与 scope → AssistantController → AssistantService → Ollama 原生 tool_calls → ReadOnlyTools → 结果回传 Ollama → 最终回答与 trace。

查询页面只提供 local 模式；内部桥接按 scope 隔离工具：local（默认）只允许 getSystemInfo、listFiles、readFile、readLastLines；gying 只允许 searchMovies、getMovieDetails。GYING 仅通过回环地址公开 GET 查询片库，禁止转存、发布、修复、管理或用户自定义 URL；不得为了修复模型行为改成任意命令执行、直接写文件或自动发送消息。保持工作区边界、敏感文件限制、链接检查、单并发、上下文预算和执行次数/时限。新增工具必须补对应的行为测试。

旧 MCP 工具通过 McpToolsConfig 中 MethodToolCallbackProvider 注册，提供 SSE /sse 和消息端点 /mcp/message。旧 MCP 含写文件、执行命令和社群工具，不能描述为只读。不要将服务默认暴露到外网，不要在测试中发布真实内容。

## GYING 结构化查询（2026-10-25）

已授权的影视修复增加结构化 MovieQueryPlanner/GyingResearchService：受限 POST 仅访问固定 loopback 的 `/api/internal/ai/catalog/query`（job/lease、结构化条件、公开元数据候选），GET documents 仅导出公共元数据。桥接凭据来自既有私有文件，不使用用户指定 URL；不得执行 SQL、转存、发帖或管理写入。模型专用配置 `LOCAL_AI_GYING_RESEARCH_MODEL`，语义索引路径来自环境，不硬编码本机盘符；工作区模式保持原 1.7B 与四项只读工具。2026-10-25已部署本轮结构化检索，具体运行包、索引和验收限制见 `docs/gying-query-plan-v2.md`。

## 验证与运行

先读 README.md 和 docs/local-setup.md。使用 scripts/local-common.ps1 获取本机的 Java/Maven/Node/pnpm 路径，不复用原电脑路径。

- 后端：Maven verify，缓存由本机配置指定。
- 前端：pnpm install --frozen-lockfile，pnpm build。
- Router：npm ci，npm test。
- 后台启动：使用原受管入口；start-local.ps1默认独立WMI启动，内部ServiceHost在Job内会拒绝，禁止绕过独立宿主检查。仅恢复原来运行的服务子集。
- 启动：scripts/start-all.bat；后端更新时先 stop-local.ps1 -Service backend，再 start-all.bat -Build。
- 停止：scripts/stop-all.bat，仅结束受管理的本项目进程。
- 生命周期：`stop-local.ps1 -CheckOnly` 只读预检，`-Graceful -Services ...` 排空选定服务并校验退出确认；任何失败禁止强杀。`-ForReboot` 仅供已安排的正常 Windows 重启，Ollama 无隔离控制台时卸载模型后仍保留进程，交由系统正常关闭。按预检 `runningServices` 子集恢复，不能额外启动原本未启用的服务。
- 实机验收：真实模型对话、真实工具调用、多轮追问、模型不可用/越界读取等失败路径、监听地址与显存占用。

使用 rg 搜索并排除 node_modules、target、dist、.git；批量结构化修改优先 Python/Node。不要提交 .local、logs、模型文件或依赖缓存。QQ/飞书/OpenClaw 属于可选集成，本机默认不启动。
