# 本地与外部 API 模型配置

聊天、影视结构化研究与语义向量可分别选择 `OLLAMA` 或 `OPENAI`（OpenAI 兼容协议）。默认保留本机 Ollama：聊天 1.7B、影视研究指令 4B、BGE-M3；不默认启用外部站点，也不增加写入、发布或命令工具权限。

## 网页配置（推荐）

在 Movie 管理菜单进入「AI 模型配置」页面（`/admin/ai-models`），分别保存聊天、研究和向量的协议、地址、模型及只写密钥。Movie 使用既有私有密钥加密保存；助手从固定回环地址通过既有 bridge token 主动同步，不开放新的可写公网端口。页面显示版本与已应用状态，未覆盖角色仍沿用启动配置，网页聊天覆盖不会把未配置的研究角色静默切到外部站点。同步失败不确认生效；每次 API 调用使用一致的地址/认证配置，保存不会触发外部测试、真实转存、发布或索引重建。

目录识别配置由 Movie backend 直接用于夸克、迅雷和百度，属于独立用途。外部向量模型仍需固定 revision 与匹配索引；模型名改变时连已缓存的旧索引也拒绝使用。

### 多站点与Responses

聊天和研究在网页各保存主站点及最多三个独立密钥的备用站点，支持启用、排序、删除和独立模型名称。备用模型名留空沿用主站，也可指定不同模型；结构化模式按用途共用，备用模型须支持对应工具或JSON输出，原结果校验与权限不放宽，回答质量可能不同。网络/超时/HTTP408、429、5xx失败时顺次切换，冷却30秒且不增加总预算。认证失败、重定向、无效输出、内容拒绝不切换；推理重试可能重复计费，不重放已执行工具。

每站可选AUTO、CHAT_COMPLETIONS、RESPONSES；AUTO只根据站点明确的HTTP400提示在同源切换Responses。Responses保留工具call_id、结构化校验和原只读边界，请求store=false。向量暂不跨站切换，建议继续使用与现有索引匹配的本地BGE-M3；生成模型更换不需要更换embedding。

兼容API成功响应可包含`error:null`，不按错误处理；非null错误仍拒绝且不泄露上游正文，也不因此切换备用站点。助手消息、工具参数、结构化结果和截断/拒绝校验保持。

模型请求明确使用项目客户端标识 `GYing-Movie/1.0`，不伪装Codex或浏览器；部分上游会拒绝默认语言客户端标识。该兼容处理不改变认证拒绝、冷却、总预算或只读权限规则，401/403仍不自动切换。

2026-12-07交付：多源、独立备用模型名、Responses及明确客户端标识已上线，238项verify及最终39项协议/同步回归通过；按原受管入口正常排空并独立升级，用户GPT配置版本15已确认，原配置/索引及其他服务保持。主站流式探针仍403；chatflow备用使用项目标识时算术请求200，默认Python标识403。同一8个合成影视夹具备用GPT8项严格匹配、旧本地4B基线5项匹配，中位耗时4.69秒/2.89秒，仅小样本，非全生产或真人评估；未改主备配置、重建索引或发布。现役与回退见[本机运行记录](local-setup.md)。

## 私有启动配置（兼容）

在仓库的 `.local/model-providers.json` 配置以下角色；该文件不进 Git。配置后仅通过原受管入口正常排空、重启 backend，不需要重启 Ollama、Router 或 Vue。

```json
{
  "chat": {
    "provider": "OPENAI",
    "baseUrl": "https://your-provider.example/v1",
    "model": "your-chat-model",
    "apiKeyFile": "C:/private/model-api.key"
  },
  "research": {
    "provider": "OPENAI",
    "baseUrl": "https://your-provider.example/v1",
    "model": "your-research-model",
    "apiKeyFile": "C:/private/model-api.key",
    "structuredMode": "JSON_SCHEMA"
  }
}
```

本机兼容服务可将 `baseUrl` 设为 `http://127.0.0.1:1234/v1`；无密钥服务省略 `apiKeyFile`。Ollama 使用 `provider: OLLAMA` 与本机地址（不带 `/v1`）。外部地址必须 HTTPS，不允许 URL 凭据、查询参数或重定向；自定义 API 前缀保留，空路径补 `/v1`。API 密钥文件只包含密钥，限制访问权限；受管启动不转发明文 `API_KEY`，不要把密钥写进 JSON、页面或 Git。

`research.provider` 未指定时继承 chat 的 provider、地址和认证；也会继承显式配置的 chat 模型，可用 `research.model` 指定另一个模型。若要不同地址或认证，必须明确指定 research 的 provider。所有模型档案均未配置时继续使用原指令 4B。本机工具聊天需要原生 `tool_calls`；研究模型需要结构化 JSON，默认 `JSON_SCHEMA`，兼容站点可显式改为 `JSON_OBJECT`，但服务端的条件/证据校验不会取消。

等价服务端环境变量使用 `LOCAL_AI_CHAT_*`、`LOCAL_AI_RESEARCH_*`、`LOCAL_AI_EMBEDDING_*`，后缀为 `PROVIDER`、`BASE_URL`、`MODEL`、`API_KEY_FILE`；研究另有 `STRUCTURED_MODE`，向量另有 `REVISION`。已有 `LOCAL_AI_MODEL`、`LOCAL_AI_GYING_RESEARCH_MODEL`、`LOCAL_AI_OLLAMA_URL` 保持兼容。

## 向量索引

切换 embedding 时必须明确配置固定 `revision`，将相同 provider、baseUrl、model、revision 用于索引构建和在线查询。OpenAI 兼容服务需支持 `/embeddings`；模型身份摘要包含四项配置。旧本机 BGE-M3 索引不会被静默复用，也不会自动改写。

用 `scripts/build-semantic-index.py --provider OPENAI --model-base-url ... --model ... --revision ... --api-key-file ... --output <新索引路径>` 先查看计划，人工确认后增加 `--run`；原本地构建方式不变。完成后再将私有 `environment.json` 的 `gyingSemanticIndex` 指向新索引。保留旧索引用于回退，不在本次上线重建生产索引。

## 验证与隐私

`/api/status` 显示真实 provider、聊天模型和研究模型，配置页面不显示 API 密钥。先检查健康与模型状态，再运行一条真实只读工具对话和影视结构化查询；HTTP 200 不等于模型或证据满足要求。

启用外部模型后，该角色的问题、历史及相关只读工具/片库证据会发往配置站点。先确认站点的隐私和留存策略；不得把密钥或敏感文件作为提示词。协议回归仅使用本机模拟 API，本次未向外部模型站点发送真实证据。回退配置时清除对应外部角色配置，通过受管入口重启 backend，并恢复匹配的本地索引路径。
