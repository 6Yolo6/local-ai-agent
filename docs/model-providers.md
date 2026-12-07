# 本地与外部 API 模型配置

聊天、影视结构化研究与语义向量可分别选择 `OLLAMA` 或 `OPENAI`（OpenAI 兼容协议）。默认保留本机 Ollama：聊天 1.7B、影视研究指令 4B、BGE-M3；不默认启用外部站点，也不增加写入、发布或命令工具权限。

## 私有配置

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
