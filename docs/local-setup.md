# 本机环境与验收记录

本文保留2026-10-16环境安装与2026-10-18初始验收基线，历史验证均按原日期解释。当前Agent部署基线更新于2026-12-08（Asia/Shanghai）；项目目录：D:/ai/local-ai-agent。

## 当前Agent部署基线（2026-12-08 21:58:12）

M0桥接优化已上线：Keep-Alive连接池、有界长轮询、配置变更先同步后领取，空闲不再独立轮询settings/heartbeat；原45秒租约、独立续期、加密回执和失败不重放保持。246项Maven verify通过；旧8884正常排空，新25608/instance3299f2c4…独立受管ready，现役不可变JAR `8a055bff84a1181e169aa2179d5b77be0fda0906d40583d4c5d7a4852684e022`。启动日志/回环入口、配置/索引及其他受管服务hash通过；Movie当前版本21已应用，聊天/研究为chatflow GPT6.1-sol Responses、无备用，向量仍本地BGE-M3。

22:05–22:06真实空闲确认间隔12.995–13.002秒，在线与配置同步持续正常；单次网站只读影视问答202→SUCCEEDED/attempt1、39.437秒、2项证据。该样本验证领取、续期和回执交付，不代表整体回答质量或长稳。正常停止窗口未恢复旧state、配置或索引，未转存发布。回执和受管回退计划在 `E:/gying-tools/releases/performance-m0-20261208/agent/`；回退目标为旧JAR0ecca4de…，须先正常排空并保留当前状态。

## 历史Agent部署基线（2026-12-07 19:36:02）

聊天和研究在Movie管理页支持主站及三个独立密钥、独立模型名的备用站点；备用模型名留空沿用主站，有界冷却切换、Chat Completions/Responses保持，模型客户端显式发送项目标识，见[模型配置](model-providers.md)。现役不可变JAR为 `0ecca4de61ed89ded83274a3d0749991b6229030b1368ac963c60b14e089d07b`，PID8884/instancee67a2671…独立受管ready；管理员身份、正常排空及启动日志通过。chatflow主站、星驰备用及独立原模型名保持，均为GPT6.1-sol/Responses；版本18已同步，向量仍本地BGE-M3。各站独立密钥及原参数、配置/索引hash和其他服务保持，未恢复旧加密state或重建索引。

243项Maven verify通过；修复客户端误判成功响应`error:null`，覆盖Chat Completions/Responses、聊天/结构化研究、工具结果及向量响应，非null错误仍拒绝且不泄露上游正文。实际Vue入口17×19、只读readFile及简短历史追问均业务200/completed，版本18确认和启动日志通过；较长追问仍上游403（31–34秒），原30秒单站预算未改，不能据此宣称复杂追问稳定。先前8个合成夹具外部GPT8项/旧4B5项、中位4.69秒/2.89秒的冻结小样本保持，非完整生产或真人评估。未发布或转存；原质量评估及安全未决保持。

上一JAR `66a5a2f7…` 与历史包保留在 `.local/runtime/backend`；回退须核当前身份正常排空，恢复对应不可变JAR再独立启动，保留当前state/配置/索引。上一版含项目客户端标识但仍误判`error:null`，回退可能恢复该故障。沿用既有备份，不新增迁移或备份计划。最终回执在 `E:/gying-tools/releases/responses-null-20261207/`；独立模型名阶段及冻结探针/题集结果仍在 `E:/gying-tools/releases/model-route-names-20261207/`，历史多源交付从Git和 `E:/gying-tools/releases/model-multi-source-20261207/` 追溯。

## 历史Agent部署基线（2026-11-03 21:12）

Agent backend已上线代码 `15a2b8a8efffaad7aabe6595c43b99433f136f11`、JAR `055f1bdc4bc8d52b8e9c2330d8a3937085d6043f96323cc2461db16f71d75eda`，运行于对应hash不可变副本。旧PID7700/instancea9366577…正常匹配stopped回执；新PID38460、instance `7d5364c2-a479-4451-b632-68cbde0afffa` 于21:11:57启动，21:12部署完成。管理员受管身份/argv、自然空闲、三份新加密检查点及独立启动通过，startup回执hostPid34128、hostInJob=false。Agent部署时保持旧Movie d701…/JAR40aa…，先升级可接受旧context的新Agent，再部署Movie backend。

Movie backend已于21:47:47（Asia/Shanghai）上线代码 `13660c92735af71e01782e529a82051f92936e2d`、image `sha256:f2b7361bc19b547611ed4e963105b9e1d38648de44a0cae4407e1e1bf30d4a44`、实际JAR `1b8a09d55b13c21b00b4bc4cbad730576e249a6d8222554518b216cf6bd494cd`，旧容器TERM143。

新检查点 `G:/gying-backups/ai-agent-query-quality-20261103-20261103T131135.560714Z` 包含旧Agent包、当前私有state/config/key/token和启动脚本三份age，manifest SHA `139a41049df84662c7825570306804d88b21e79afca676a9ed247414e5adcbfb`。每份大小/hash与完整认证解密回执绑定通过；21:18独立只读复核25项通过，没有重复解密。新PID的stored/lifecycle/创建时间/监听与不可变JAR一致，5000/21434/5002/3000四本机入口200；普通权限下当前argv仍为UNKNOWN，部署期管理员argv证明按已审查helper与回执核对。Agent部署及21:18复核期间，Ollama/Router/frontend身份和config/key/token/index/state保持；未执行应用回退、消息、发帖或转存。

Movie最终五份age检查点位于 `G:/gying-backups/ai-query-quality-backend-20261103-20261103T134656.321321Z`，完整认证与离线内容通过；配置与其他容器保持，日常备份已应用新增覆盖并完成dry-run。出现新requestHashVersion2任务身份后禁止旧Movie自动回退，保留当前SQL/state/key，优先前向修复；两侧回退须先检查兼容性。

上线后本机7个与公网7个入口分次通过。公网使用7897既有代理，默认UA初次出现1010、浏览器UA首轮3项URLError，原失败保留，随后定向只读复验成功；这不构成浏览器页面验收。

21:53:54–21:55:10网站USER专项执行原dev-v3-06三轮及dev-v3-09一轮，共4次提交，无重试；4 executed/4 SUCCEEDED、机械4通过/0失败。previousJobId链正确，第三轮指向第一轮列表候选1MeM，片库导演字段为David Barnard；150>100进入有效澄清。模型诊断满足2/未满足1/证据不足1，真人0；RAYE电视特辑的mv/类别冲突仍未解。test已恢复disabled/有效设备0/token401，密码与USER角色保持，临时cnf删除。该专项不覆盖原15轮整套重跑、完整网站多轮及真人验收。 网站证据在Movie仓库 `docs/evaluation/query-quality-20261103/` 下的 `website-report.json`、`website-runtime.json`、`website-contract-validation.json`、`website-review.json`、`website-answers.md` 和 `website-review.md`，原始结果、实际正文、机械验证及模型诊断分别保存。

本轮Agent173项verify及compile通过。原隔离15轮绑定Movie4f73846f…/Agent055f…，15次completed；模型诊断满足5/部分有用2/有效澄清2/未满足4/证据不足2，三维完整12、事实维度未知3、真人0。Movie审查后作者兼主演/执导的额外边界构建没有重跑模型；原15轮未整套重跑，上线后另做上述4轮网站专项，不能改写原评分。第一阶段仍未完成，核心主题误判、分类与电影身份冲突、生产多轮页面及真人验收继续保留。58 PASS/11 FAIL/1 UNKNOWN安全门禁未关闭；本次在用户明确“可部署”后的限定业务范围执行，不计整体安全加固完成。

本轮证据位于Movie仓库 `docs/evaluation/query-quality-20261103/agent-deployment.json` 和同目录README；实际部署回执、助手与计划在 `E:/gying-tools/releases/ai-query-quality-20261103/deployment-agent-20261103/`。回退须先按当前身份正常排空/停止，恢复旧JAR1f9d…并沿受管入口启动，保留当前SQL/state/key；旧Agent不接受新Movie历史字段，两侧回退需按兼容顺序协调，不能单边让旧Agent接收新context。旧环境安装与以下历史验收继续按原时点解释。

## 历史Agent部署基线（2026-11-01 17:12）

仅Agent backend上线最终代码e19b6b16对应JAR `1f9d9628fbe2cdbb50190c12fcda60ae9870daeb1563caaf84ecef5ddf09f07d`，使用对应hash不可变runtime。管理员受管身份/argv与自然空闲通过，旧PID9516正常匹配stopped回执，新PID7700/instancea9366577…独立ready、hostInJob=false；完整部署门禁与root只读绑定复核passed。影视研究模型仍为指令4B，工作区仍1.7B；Ollama21434、Agent5000、Router5002、Vue3000仅loopback，11,272条索引及其hash保持。

新检查点 `G:/gying-backups/ai-agent-quality-20261031-20261101T091153.915087Z` 三份age hash/完整认证解密通过，manifest533d9247…；Movie实际image/JAR/配置、其他12容器和Ollama/Router/frontend/config/key/token/index保持，当前加密state保留。只恢复应用的回退须正常排空/按身份停止，再恢复旧JAR；不恢复旧SQL/state、删除数据或重放任务。该阶段证据见Movie仓库 `docs/evaluation/quality-improvement-20261031/deployment-final-20261101.md`，原始部署与核对材料位于 `E:/gying-tools/releases/ai-quality-improvement-20261031/deployment-20261101-continued/`。

四问串行真实Agent观测均HTTP/API200 completed、程序0失败，总耗时39.0秒；第1与第4正文未列片名，第4原始对白仍未核验，模型复核为满足2/未满足1/有用但不完全1，有效澄清0、真人新增0，不计四条全部满足。网站USER10场景/15轮、真人验收及独立质量提升率未覆盖；Movie G01–G11未关闭。上午回退、16:59取消及以下旧验收均保留原日期，不能作为当前包身份。

## 环境安装历史基线（2026-10-16/18）

| 组件 | 版本 / 设置 | 本机路径 |
| --- | --- | --- |
| GPU | GTX 1650 Ti，4096 MiB，驱动 560.94 | 使用 CUDA 12 |
| Java | 已有 JDK 17.0.1 | D:/Java17/jdk-17.0.1 |
| Node.js | 已有 20.17.0 | D:/nvm/nodejs/node.exe |
| Maven | 3.9.9，官方 SHA512 已核验 | G:/local-ai-agent/runtime/apache-maven-3.9.9 |
| pnpm | 10.28.2，独立安装 | G:/local-ai-agent/runtime/pnpm/node_modules/.bin/pnpm.cmd |
| Ollama | 0.11.11，官方 SHA256 已核验 | G:/local-ai-agent/runtime/ollama-0.11.11 |
| 模型 | qwen3:1.7b，Q4_K_M | G:/local-ai-agent/models |
| 依赖缓存 | Maven、npm、pnpm | G:/local-ai-agent/cache |

原有 G:/Ollama 0.5.7 安装及其他已有模型未替换。未修改系统 PATH。私有路径保存在 .local/environment.json，不进 Git。

模型大小为 1,359,293,444 字节，摘要为 8f68893c685c3ddff2aa3fffce2aa60a30bb2da65ca488b61fff134a4d1730e7。标签为 qwen3:1.7b，Ollama 元数据 parameter_size 显示 2.0B。

4096 上下文、thinking=false、单并发时，Ollama 报告 GPU 模型占用 2,335,211,861 字节，约 2.18 GiB。短句首次加载约 5.36 秒；不作为通用性能基准。重启后 Ollama 会按当时空闲显存自动调整 GPU/CPU 分配，另一次记录 GPU 为约 1.57 GiB，因此不能承诺始终全量驻留 GPU。默认不启动第二模型、llama.cpp、AnythingLLM 或机器人网关。

## 已实现

- 原生工具循环、多轮历史、真实模型和工具 trace、动态工具清单。
- 四项自主只读工具：getSystemInfo、listFiles、readFile、readLastLines。
- readFile 固定读取前 3000 字符，单文件最多 256 KiB，显式返回截断标志。
- 拒绝工作区外路径、符号链接/目录联接、网络路径、NTFS 数据流及私有配置/凭据路径。
- 最多 4 次工具调用、6 轮推理、180 秒总时限、单工具 5 秒、单请求并发。
- 4K 上下文预算预检，裁剪较早历史并提示；工具证据截断时提示，仍超限报错。
- 小模型返回工具协议文字时有限重试；不将文字当成可执行指令，仍异常则报 MODEL_RESPONSE_INVALID。
- 全局 trace 只保留最近 200 条内存记录，省略文件正文；当前请求可展开具体返回结果。
- Router 统一进入助手，不再额外加载分类模型。
- 旧 MCP 单独保留 17 项工具，包含写文件、命令和外发能力；自主助手不调用这些能力。
- GYING 只读工具与独立内部桥接：公开 GET 搜索/详情、NORMAL 且已审核资源过滤、来源与本次查询时间。2026-10-20 起片库使用入口移至 GYing 项目页面，本机 Vue 只提供本地查询；内部权限隔离保留。站内 `/dbt/` 账号种子下载入口不返回，磁力和网盘归档保留。
- GYING 无本次工具调用的回答先触发一次原生查询重试，仍无调用时返回 GYING_EVIDENCE_REQUIRED；不接受凭记忆编造的片库结果。
- RAG、API Key/配额、机器人发布为后续阶段。

## 验收

- 2026-10-19 独立 Maven verify：47 项测试通过，无跳过，包含真实 Windows 符号链接、GYING GET/资源过滤、桥接回传重试不重复推理、自然片名提取和生命周期身份校验。
- 前端会话处理：5 项通过；独立 pnpm 10.28.2 frozen-lockfile 完整安装和生产构建成功。
- Router HTTP：6 项测试通过；npm ci 成功。npm 审计报告现有锁文件含 6 项依赖漏洞（3 moderate、2 high、1 critical），本轮没有扩展为依赖升级。
- Node 生命周期：2 项通过，验证旧实例请求拒绝与先排空再写完成确认。
- 真实模型：目录列表、读取 package.json 并准确回答 name/dev、连续追问均通过。
- 真实边界：越界返回 PATH_DENIED；删除请求拒绝；伪造 system 历史在调用模型前拒绝。
- 停止本项目 Ollama 后返回 MODEL_UNAVAILABLE 与错误 trace，已重新启动恢复。
- Edge 浏览器：真实聊天、发送 2 条 history 的追问、展开工具记录、真实日志和动态工具页面通过，无 pageerror。
- MCP SSE：/sse 初始化、notifications/initialized、tools/list 成功，发现 17 项工具；没有执行外发或写入。
- PowerShell 脚本语法、重复启动和按进程归属停止已验证。

验收 JSON 和截图在 .local/，不进 Git。Vite 有依赖注释及 bundle 大小提示，构建成功。小模型仍可能理解错误，不能把本次验收等同于通用问答准确率评测；具体依据可查看执行记录。

## 启停与恢复

运行 scripts/start-all.bat，访问 http://127.0.0.1:3000。检查 scripts/check-local.ps1；停止 scripts/stop-all.bat。

服务只监听 127.0.0.1，后台启动。停止脚本核对 PID、启动时间和可执行文件，只结束本项目管理的进程。

2026-10-18 已将 backend、router、frontend 按实例握手平滑停止并重新部署；退出后均验证原进程消失、端口释放与匹配的 stop.completed.json。后端在途真实模型请求另行验收：10:15:58.634 开始 draining，10:15:58.924 完整回答返回，10:15:59.039 才写入 stopped 确认；没有强制结束进程。

`stop-local.ps1 -CheckOnly` 只读预检，最后一行 JSON 提供 runningServices 与 instances；`start-local.ps1 -Services ...` 仅恢复指定服务。2026-10-18当时的 Ollama 存量进程无可验证隔离控制台，普通全量 stop 在预检拒绝，三个应用可用 `-Services frontend,router,backend -Graceful` 独立停止。`-ForReboot` 仅用于已安排的正常 Windows 重启：先排空应用、确认无已连接客户端、卸载所有模型，再标记 Ollama 仍运行并交由 Windows 正常关机。此验收没有重启电脑，也没有强杀 Ollama。

原始源码归档：G:/local-ai-agent/backups/dacb308-source.zip。
旧 pnpm 11 前端依赖备份：.local/frontend-node_modules-pnpm11。
当前使用的是独立 pnpm 10 安装的依赖。

2026-10-19 已恢复片库空闲连接问题，并部署本机 outbound bridge 代码；生产桥接凭据随后经用户批准启用（2026-10-19/20）。真实 Qwen 搜索星际穿越、15 秒空闲后用 id `bDeK` 追问详情/两条存量资源、明确片名提取和批量请求拒绝均通过。项目网页中英/明暗/手机桌面、匿名登录、历史、失败/离线/新对话五组隔离浏览器场景通过。外部资源可用性和真实群消息未验收。

后端启动改为 `.local/runtime/backend/<SHA256>/local-ai-agent.jar` 的校验副本，避免直接 Maven 打包覆盖运行中的 JAR。旧运行文件被失败打包替换后产生依赖缺失、排空失败的问题已通过恢复完整构建及正常退出信号修复；随后实例正常握手停止和重新启动通过。没有强杀或重启电脑。构建/候选证据位于 `E:/gying-tools/releases/ai-assistant-20261019`；本机原包保存在 `G:/local-ai-agent/backups/ai-catalog-20261019/before.jar`。

本次替换前的运行包保存在 `G:/local-ai-agent/backups/local-ai-20261018/previous-local-ai-agent.jar`，SHA-256 为 `0D717D8246BE3FDD25A54B040CA7C5D899DC5478FEEAACBF533D5A91D6CA4071`。生命周期身份、真实浏览器/模型与排空证据保存在 `.local/qa/`，不进 Git。回退后端时先按相同握手停止 backend，再复制此包到 backend/target/local-ai-agent-1.0.0.jar 并用 start-local.ps1 -Service backend 启动。

如需撤回代码，使用正常 Git revert 提交，先停本项目服务，再切换版本并重新构建。原始版本含旧电脑路径，不能直接作为本机可运行包替换。不要重置或删除用户数据；独立安装的运行环境可保留用于恢复。


## 本机查询页面简化（2026-10-20/21）

按用户要求移除本机 Vue 的 GYING 片库模式选择器、片库示例和模式切换；查询固定发送 `scope=local`，只展示本地只读工具。项目网页和 OpenClaw 继续通过内部桥接使用 GYING 查询能力，本次未更换后端/模型，也未重建其监听。

2026-10-21 续验：会话测试五项全部通过、Vite 生产构建成功；真实运行 Vue 两个视口（390/1440px）均无片库选择器，fixture 查询发送 local 与空初始历史，无 pageerror。生产内部 GYing 队列仍完成真实自然语言“星际穿越”提取并回复库内资源，批量请求拒绝；没有群消息、转存或发布测试。原生产安全待办不由本次页面简化关闭。

构建有既有依赖注释和包大小提示。源码与浏览器证据分别保存在两仓库和 `E:/gying-tools/releases/ai-recommendations-20261020`；本机 Vite 运行服务直接读取源码，未额外重启应用。

## 2026-10-23 可靠性部署

本机backend已切换源码e11c631对应JAR，SHA-256 `2bd021c614de620fe594c0096dc892313f221093c1f18ee37bed8a414865e815`；使用对应hash的不可变运行副本。`.local/gying-state-key.bin`仅所有者ACL，启动器已启用`.local/ai-state/bridge.bin`加密回执；两侧独立状态key不进Git。GYing backend同步部署3052f2c，45秒可续期租约已使用。

新包真实模型7场景8轮8/8程序回归通过，6个成功回答仍待人工复核。真实生产内部查询/批量拒绝通过，转存/发布审计未变，无真实外发。两后端平滑停止并重启后2条已完成服务端任务恢复，attempt不变；本机加密空状态认证通过。生产崩溃/回执丢失未注入，真实网站登录用户仍待验收。

回退旧JAR与有效覆盖保存在`E:/gying-tools/releases/ai-reliability-20261023/`。两个加密检查点`G:/gying-backups/20261023T044352.387300Z`与`G:/gying-backups/20261023T045302.843250Z`每份14产物hash/完整认证解密通过，含状态key和QQ/微博卷；不是异机恢复。回退先排空，保留新状态及key，旧包不恢复新增任务。12:43–12:54运行观察ERROR/Exception为0；仅本机backend/GYing backend替换，前端/router/Ollama保持原实例。生产11项安全门禁失败继续保留，本次为同候选明确批准。

现役日常备份配置已追加本机state/key、GYing状态key卷及部署覆盖；原配置加密/认证保存，dry-run通过，下一次日常完整运行尚未验收。


## 2026-10-25 查询修复与服务恢复

GYING结构化查询增加独立影视模型、公开元数据向量索引、原文核验与真实Bing搜索，16:00–16:01已部署。早期82项候选与旧运行包记录是上线前状态；最终查询部署87项verify和装配回归通过，后续服务补丁91项verify通过，不再将早期候选写成当前包。Ollama保持0.11.11；影视为`qwen3:4b-instruct-2507-q4_K_M`，工作区仍1.7B。Node当前24.22.1，上面10月18的20.17.0是历史基线。

17:19–17:20仅平滑替换本机backend，当时的代码`cd79797`、运行JAR SHA`33d9b6748cdac41f82e7d7ac9afbcda4f672d2bf71fce640c235f8e3efdf3c37`。该轮11,272条生效索引SHA`f74cb9c6afd7c5b029305a3c0a141a3d1348eb5116285fb7de43bcdbc9b43eb4`。启动器默认WMI创建独立隐藏启动壳，避免受调用方Job退出影响；内部ServiceHost若仍在Job中拒绝启动。6项真实合成Job行为与9项研究配置验证通过，完整JAR隔离健康/握手/优雅退出通过。只用`scripts/start-local.ps1`或原start-all入口恢复已选定服务，不绕过受管启动器手工后台启动。

片库冷读取原10秒超时改为read/call30秒，仍受总体deadline约束；真实条件/语义/Bing及生产只读队列已完成，9入口符合预期。小模型仍有额外人物排除/年份边界偏差，不能把completed等同全正确。网站登录条件查询未复验；未转存、发帖或发消息。回退三份age认证材料在`G:/gying-backups/ai-agent-20261025T091941.886931Z`，只恢复应用并保留当前加密state/key。Movie安全58 PASS/11 FAIL/1 UNKNOWN为前序复检，本补丁未关闭原风险。

2026-10-25当时20:00 +08单次优雅重启为Ready；只读绑定及readiness通过，未立即执行或重复登记，重启后仍需ASUS登录恢复。详见[结构化检索](gying-query-plan-v2.md)及Movie仓库`docs/ai-assistant-availability-20261025.md`。

## 2026-10-28 重启后端口恢复

10月27日20:03真实重启后，Windows TCP排除范围11402–11501覆盖11434，Ollama实际bind失败10013；原登录恢复未完成。10月28日18:20–18:21正常退出子进程已结束的精确旧Node宿主，将私有 `.local/environment.json` 的 `ollamaPort` 设为21434。启动、后端 `LOCAL_AI_OLLAMA_URL`、健康、模型卸载、实例端口检查和正常停止共用此端口；Ollama、Agent5000、Router5002、Vue3000全部只监听127.0.0.1。

Ollama保留独立隐藏控制台，新增子日志仅继承指定三个句柄；新生命周期目录与child日志ACL仅当前用户/SYSTEM/Administrators。当时业务JAR仍为10月25日SHA `33d9b6748cdac41f82e7d7ac9afbcda4f672d2bf71fce640c235f8e3efdf3c37`，模型与索引未替换。Movie维护runtime同步读取同一私有端口配置，原journal=recovered、0 pending、Worker已由原guard还原。

配置14项、身份/退出7项、Node4项、Windows Job6项、新目录/日志ACL3项及原console fixture12项通过。真实1.7B读取package/Router返回正确名称与dev命令；4B片库查询成功。简短历史追问未正确利用上下文，网站登录用户链路未复验。九入口健康不等于所有AI质量场景通过。

原配置/脚本、现役runtime备份和验证在 `G:/gying-tools/restart-20261018/recovery-20261028/port-21434-recovery/`。回退先按实例正常排空/停止AI，再确认11434可绑定；当前仍被保留时保持21434。独立索引构建命令需要显式传 `--ollama http://127.0.0.1:21434`；未运行索引重建或下载模型。
