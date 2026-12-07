<template>
  <div class="page-wrap">
    <h1 class="page-title">本机配置</h1>
    <section class="config-block">
      <h2>本地 / 外部 API 模型</h2>
      <p>默认使用本机 Ollama，也支持 OpenAI 兼容 API（外部 HTTPS 或本机兼容服务）。聊天、影视研究和向量模型可分别配置，Router 仍统一交给助手处理。</p>
      <dl><dt>推理引擎</dt><dd>{{ store.status.engine || 'ollama' }}</dd>
        <dt>当前模型</dt><dd>{{ store.modelName }}</dd>
        <dt>影视研究模型</dt><dd>{{ store.status.researchModel || '等待后端返回' }}</dd>
        <dt>工作区</dt><dd>{{ store.status.workspaceRoot || '等待后端返回' }}</dd>
        <dt>工作模式</dt><dd>{{ store.status.assistantMode || 'read-only' }}</dd></dl>
    </section>
    <section class="config-block">
      <h2>网页配置与验证</h2>
      <p>在 GYING 管理后台的「AI 模型配置」页面编辑并保存聊天、影视研究、语义向量和三盘目录识别模型。密钥加密保存、不回显；本地助手通过既有认证桥接同步，后台显示「已应用」后生效，无需为模型配置重启服务。</p>
      <p>在私有 .local/model-providers.json 配置 chat / research / embedding 的 provider、baseUrl、model 和 apiKeyFile，再仅重启受影响的 backend。provider 为 OLLAMA 或 OPENAI；密钥放在独立私有文件，页面不会显示密钥。</p>
      <p>启用外部 API 后，对应问题和只读工具证据会发送到该站点。默认不启用外部调用；外部向量模型还须配置固定 revision 并另建索引，不能直接复用本地 BGE-M3 索引。</p>
      <pre>Ollama           http://127.0.0.1:11434
后端健康检查      http://127.0.0.1:5000/api/health
助手查询接口      POST /api/assistant
可选 Router      POST http://127.0.0.1:5002/api/agent</pre>
    </section>
    <section class="config-block">
      <h2>只读查询范围</h2>
      <p>可用工具以“只读工具”页的实时清单为准。文件读取受工作区边界保护。每次模型和工具执行均可在对话回复与“执行日志”中核对。</p>
      <p>当前阶段支持本机查询，暂不启用文件写入、命令执行或社群消息发布。</p>
    </section>
    <section class="config-block">
      <h2>MCP 接入地址</h2>
      <pre>{{ store.status.mcpEndpoint }}</pre>
    </section>
  </div>
</template>

<script setup>
import { useAgentStore } from '@/stores/useAgentStore.js'
const store = useAgentStore()
</script>

<style scoped>
.page-wrap { height: 100vh; overflow-y: auto; padding: 24px; display: flex; flex-direction: column; gap: 20px; }
.page-title { font: 700 20px var(--font-mono); color: var(--text-1); }
.config-block { background: var(--bg-card); border: 1px solid var(--border); border-radius: 8px; padding: 18px; }
h2 { font-size: 14px; color: var(--accent); margin-bottom: 12px; }
p { font-size: 13px; line-height: 1.8; color: var(--text-2); margin-top: 8px; }
pre { margin-top: 12px; font: 12px/1.8 var(--font-mono); color: var(--text-1); white-space: pre-wrap; overflow-wrap: anywhere; }
dl { display: grid; grid-template-columns: 90px 1fr; gap: 12px; margin-top: 18px; font-size: 12px; }
dt { color: var(--text-2); } dd { overflow-wrap: anywhere; font-family: var(--font-mono); }
</style>
