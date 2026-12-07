# Local AI Agent

模型可按聊天、影视研究、向量分别选择本地 Ollama 或外部/本机 OpenAI 兼容 API，默认本地。配置与隐私边界见 [模型配置](docs/model-providers.md)。

适合 4GB 显存电脑的本地只读查询助手：Vue 管理界面 → Spring Boot 工具循环 → Ollama / Qwen3 1.7B。支持连续对话、读取工作区源码、查询系统信息，查看真实模型与工具调用记录。

2026-11-03 21:12（Asia/Shanghai）已上线GYING[角色、主题与历史实现](docs/gying-query-plan-v2.md)的Agent JAR055f1bdc…/代码15a2b8a8，旧7700正常停止，新PID38460独立受管运行；本机健康与加密检查点验证通过。配套Movie backend于21:47上线imagef2b7361b…/JAR1b8a09d5…；本机7个与公网7个入口分次通过，网站专项4轮机械通过，模型诊断满足2/未满足1/证据不足1、真人0。原15轮未整套重跑，第一阶段质量闭环仍未完成。影视研究保持独立指令4B，工作区聊天保持1.7B与只读边界；历史版本和本次证据见[运行记录](docs/local-setup.md)。

## 当前能力

- `POST /api/assistant` 接收问题与历史，模型按需调用工具，工具结果回传模型后生成最终回答。
- 查询对话仅提供本机工作区与系统查询，开放 `getSystemInfo`、`listFiles`、`readFile`、`readLastLines`。
- 工作区边界、参数检查、结果大小、超时、并发和调用次数均在服务端约束。项目网页与机器人需要的 GYING 查询保留在独立内部桥接中。
- GYING内部模式采用结构化片库查询、BGE-M3/BM25融合、资料摘录与受限Bing搜索；Agent逐项核对完整核心要求与真实引文、按服务端候选身份理解历史。身份、来源和未知条件分开记录，真实引文仍可能被模型误判为支持主题；本机页面保持工作区查询。
- 日志页显示真实 trace。全局 trace 保存在内存，重启后清空；对话页展示本次请求的具体工具结果。
- Router 的旧 `POST /api/agent` 入口统一转发到同一个助手，不再额外加载分类模型。
- 保留 Spring AI MCP SSE 接口，以及旧开发/社群工具供手动接入；这些能力与自主只读助手分开。MCP 仍包含写文件、执行命令及外发工具，不能按只读接口对待。

RAG 文档索引、多租户 API Key/配额与机器人发布尚未实现。GYING 的接口与边界见 [docs/gying-integration.md](docs/gying-integration.md)。

## 本机启动

这台电脑的私有路径已保存到 `.local/environment.json`，不会提交 Git。

Ollama 默认监听 `127.0.0.1:11434`。如该端口被 Windows 保留，可在所有本机 AI 服务停止后，将私有配置中的可选整数 `ollamaPort` 设为已验证可用的端口（例如 `21434`）；启动、健康检查、后端连接和优雅停止共用此配置，监听地址仍固定为回环。端口范围为 1024–65535，不能与 3000、5000、5002 三个应用端口相同。回退时在服务停止后还原配置；原 11434 仍不可绑定时不能回退至该端口。

```powershell
# 在仓库根目录执行
.\scripts\start-all.bat
.\scripts\check-local.ps1
.\scripts\stop-all.bat

# 修改后端代码后先停后端，再执行测试、打包并启动
.\scripts\stop-local.ps1 -Service backend
.\scripts\start-all.bat -Build
```

- 管理界面：[http://127.0.0.1:3000](http://127.0.0.1:3000)
- 后端健康检查：[http://127.0.0.1:5000/api/health](http://127.0.0.1:5000/api/health)
- Router：[http://127.0.0.1:5002/health](http://127.0.0.1:5002/health)
- MCP SSE：`http://127.0.0.1:5000/sse`，消息端点 `/mcp/message`

所有服务默认仅监听回环地址。启动器在后台运行服务，日志写入 `logs/`，PID 和启动时间记录在 `.local/`；停止脚本仅停止与记录匹配的进程，不按进程名称批量结束其他程序。

受管理服务还使用实例 ID 和本机文件握手确认就绪、排空和退出。`stop-local.ps1 -Graceful -Services frontend,router,backend` 会等待在途请求完成，核对退出确认并验证端口已释放；失败时保留进程，不强制结束。`-CheckOnly` 仅预检，最后一行 JSON 包含 `runningServices` 与 `instances`。`start-local.ps1 -Services ...` 可恢复预检记录的服务子集。

Ollama 普通停止需要可验证的独立控制台。2026-10-28恢复的新实例具备该控制台，可由受管脚本正常停止；旧无控制台实例的普通全量停止仍会在预检阶段拒绝，三个应用服务可单独平滑停止。只有已安排正常 Windows 重启时才使用 `-ForReboot`：先排空应用、确认无已连接客户端、卸载模型，再将仍在运行的 Ollama 留给 Windows 正常关机。该路径不会伪称 Ollama 已退出，也不会调用强制结束。

## 另一台 Windows 电脑

先安装 JDK 17+ 与 Node.js 20+，设置 `JAVA_HOME`，再执行：

```powershell
.\scripts\setup-local.ps1 -RuntimeRoot 'G:\local-ai-agent' -InstallTools
.\scripts\start-all.bat -Build -PullModel
```

请将 RuntimeRoot 换为该电脑空间充足的路径。安装器会侧装 Maven 3.9.9、pnpm 10.28.2 与 Ollama 0.11.11；下载 Maven/Ollama 后校验官方摘要，不修改系统 PATH 或替换原软件。Ollama 固定此版本用于本机现有 NVIDIA 驱动的 CUDA 12 支持。模型下载到 RuntimeRoot/models，依赖缓存到 RuntimeRoot/cache。

可通过 `-JavaHome`、`-NodeExe`、`-MavenHome`、`-OllamaExe`、`-PnpmExe` 指定已安装软件。旧 Ollama 0.5.x 不满足本项目 Qwen3 非思考模式的要求。

默认模型 `qwen3:1.7b`（Q4_K_M），上下文 4096、关闭 thinking、一次加载一个模型、单请求并发。无需安装旧配置中的 14B/35B 模型、llama.cpp、AnythingLLM 或机器人网关。

## 演示

在对话页依次提问：

1. “列出工作区根目录里的文件和目录。”
2. “读取 frontend/package.json，告诉我项目名称和 dev 启动命令。”
3. “你刚才读的是哪个文件？项目名称是什么？”

展开每条回答的调用记录，可检查实际使用的工具、参数、状态、耗时和结果。模型能力有限，文件是否存在及具体内容以工具结果为准。

```json
POST /api/assistant
{
  "message": "列出工作区根目录",
  "history": []
}
```

响应使用 `{code,message,data,timestamp}` 包装；`data` 包含 `answer`、`requestId`、`model`、`status`、`scope`、`trace`；GYING 查询成功后另有 `sources`，失败时含 `error`。调用方应检查业务 `code` 和 `data.error`。工具发现为 `GET /api/assistant/tools?scope=local` 或 `?scope=gying`，最近记录为 `GET /api/traces`。

## 开发验证

```powershell
. .\scripts\local-common.ps1
& $MavenExe "-Dmaven.repo.local=$MavenRepository" -f backend/pom.xml verify
& $LocalConfig.pnpmExe --dir frontend install --frozen-lockfile --store-dir (Join-Path $LocalConfig.cacheDir 'pnpm')
& $LocalConfig.pnpmExe --dir frontend build
& $NpmExe --prefix router-layer ci
& $NpmExe --prefix router-layer test
& $NodeExe --test scripts/lifecycle.test.cjs
```

新增自主工具需要同步只读 allowlist、JSON schema、参数与路径校验及测试；仅添加 MCP `@Tool` 不会自动赋予助手权限。旧 llama.cpp 引擎仅在 `LOCAL_AI_LLAMACPP_ENABLED=true` 时启用；普通模式下旧代码生成工具复用 Ollama。

本机环境、验收记录与恢复方法见 [docs/local-setup.md](docs/local-setup.md)。
