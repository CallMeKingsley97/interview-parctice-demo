# 本地调试：远端连接与 GLM 替换

> 日期：2026-12-05
> 范围：当前工作区。本地联调对象是 `interview-parctice-demo`。`vcc/` 是正式门户，数据库 113 在那边，不在这场 demo 里。
> 下面第 0 节是已经落地的本地值和还原步骤。第 1 节之后是替换前的排查，其中“仍是 Azure”“还没落地”描述的是动手之前的状态。
> 页面默认仍提交 B1、智谱 `speak()` 无声、无凭据时降级到 Azure Speech、失败会话无法结束，这四项的改法见 `issues/local-speech-fix-2026-12-05.md`。

## 0. 已落地的本地值，以及怎么切回远端

2026-12-05 已改。`vcc/` 没动。重启 Agent 和后端后才会读到新的 `.env`。

切回远端时，只改两个 `.env`。代码可以留着：思考开关只在地址包含 `bigmodel.cn` 时发送；`application.yml` 不设环境变量时仍是 Flyway 开启、语音默认 B1。

### 0.1 现在的本地值

`interview-parctice-demo/.env`

| 变量 | 本地值 |
|---|---|
| `DB_URL` | `jdbc:postgresql://127.0.0.1:5432/interview` |
| `DB_USER` | `interview` |
| `DB_PASSWORD` | `interview_local` |
| `FLYWAY_ENABLED` | `true` |
| `SPEECH_DEFAULT_MODE` | `B2` |
| `AZURE_REALTIME_ENDPOINT` | `wss://open.bigmodel.cn/api/paas/v4/realtime` |
| `AZURE_REALTIME_DEPLOYMENT` | `glm-realtime-flash` |
| `AZURE_REALTIME_API_VERSION` | 空 |
| `AZURE_REALTIME_API_KEY` | 智谱 key，前缀 `76b46576` |

`interview-parctice-demo/agent/.env`

| 变量 | 本地值 | 替换前 |
|---|---|---|
| `AGENT_LLM_PROVIDER` | `openai` | `azure` |
| `AGENT_LLM_BASE_URL` | `https://open.bigmodel.cn/api/paas/v4` | `https://vccdevpublic.openai.azure.com/openai/v1` |
| `AGENT_LLM_MODEL` | `glm-4.6v` | `gpt-4.1-mini` |
| `AGENT_LLM_API_KEY` | 与上面 Realtime 同一把智谱 key | `model-info.md` 的 `AZURE_OPENAI_API_KEY` |
| `AGENT_LLM_API_VERSION` | `2024-10-21`（openai 提供方不会带上） | `2024-10-21` |
| 超时、并发、温度 | 未改 | 计划 9 秒，对话 10.5，小结 13.5，报告 23，并发 4，温度 0 |

代码：

| 文件 | 改动 | 不设本地变量时的行为 |
|---|---|---|
| `agent/app/llm/client.py` | 主机名包含 `bigmodel.cn` 时请求体加 `thinking.type=disabled` | Azure / OpenAI 不带该字段 |
| `backend/src/main/resources/application.yml` | `spring.flyway.enabled` 改为 `${FLYWAY_ENABLED:true}` | `true` |
| 同上 | `interview.speech.default-mode` 改为 `${SPEECH_DEFAULT_MODE:B1}` | `B1` |

Realtime 在这次替换前就已经是智谱，没有再改地址和模型。B2 的 `speak()` 仍会空回复，念稿还没有接上。本地默认 B2 后，页面不选模式也会走这条通道。

### 0.2 切回 Azure 远端

把 `agent/.env` 的模型四项改回：

```bash
AGENT_LLM_PROVIDER=azure
AGENT_LLM_BASE_URL=https://vccdevpublic.openai.azure.com/openai/v1
AGENT_LLM_API_KEY=<仓库根目录 model-info.md 的 AZURE_OPENAI_API_KEY>
AGENT_LLM_MODEL=gpt-4.1-mini
AGENT_LLM_API_VERSION=2024-10-21
```

超时、并发、温度保持现在的数值。

把 demo 根 `.env` 的 Realtime 改回 `model-info.md` 开头的 Azure Realtime。部署名是 `gpt-realtime-2.1-mini`，区域是 `westus3`：

```bash
AZURE_REALTIME_ENDPOINT=wss://xuan-maeyg2fb-westus3.openai.azure.com/openai/v1/realtime?model=gpt-realtime-2.1-mini
AZURE_REALTIME_API_KEY=<model-info.md 里 realtime 那一段的 key>
AZURE_REALTIME_DEPLOYMENT=
AZURE_REALTIME_API_VERSION=
```

`DEPLOYMENT` 和 `API_VERSION` 留空。这条 URL 已经带了 `model`，再拼一次部署名会被拒绝。

语音默认改回 B1：删掉 `SPEECH_DEFAULT_MODE`，或写成 `B1`。B1 仍需要另行补上 `AZURE_SPEECH_KEY` 和 `AZURE_SPEECH_REGION`，这两项替换前就是空的，`model-info.md` 里也没有。

数据库不用指回 113。这场 demo 替换前就没有连 113，删掉根 `.env` 里的 `DB_URL`、`DB_USER`、`DB_PASSWORD` 后，`dev.sh` 仍会落到 `127.0.0.1:5432/interview`。`113` 只属于 `vcc/`。

## 结论

本地要跑通的是 demo，不是 `vcc`。demo 的数据库已经在本机 `127.0.0.1:5432/interview`，账号 `interview` / `interview_local` 可以登录，Flyway 1、2、3 都成功。前端也只代理到本机 `8080`。

还连着远端的是模型：

| 链路 | 现在指向 | 本地调试应改成 |
|---|---|---|
| Agent 文字、看图、出题、评分 | Azure `gpt-4.1-mini`，`vccdevpublic.openai.azure.com` | 智谱 Chat Completions。同一把 key。模型用 `glm-4.6v` |
| B2 听和念稿 | 智谱 `glm-realtime-flash`，配置已写上 | 保持。模型能建连，也能出声，但当前 `speak()` 念不出声音 |
| B1 听和合成 | Azure Speech，key 和 region 都是空的 | 本地不要走 B1。页面选 B2 |

`113` 是正式项目 `vcc` 的开发库 `172.31.7.113:5432`，以及同机上的 Redis、门户和 AI 服务。demo 的 `application.yml` 和 `dev.sh` 默认都是本机 PostgreSQL，没有 113。

## 1. Demo：已经在本机的部分

这些不用改。

| 用途 | 位置 | 实际地址 |
|---|---|---|
| 数据库默认值 | `backend/src/main/resources/application.yml` 的 `spring.datasource.url` | `jdbc:postgresql://localhost:5432/interview` |
| 启动脚本默认值 | `dev.sh` | `127.0.0.1:5432`，用户 `interview`，密码空或占位符时用 `interview_local` |
| 本机库 | 已在听 `127.0.0.1:5432` | 库 `interview`，属主 `interview`。表有 session、plan、slot、report、section、snapshot、transcript |
| Agent | `application.yml` 的 `interview.agent.base-url` | `http://localhost:8000` |
| 浏览器 | `frontend/vite.config.ts` | `/api`、`/ws` 转到 `localhost:8080` |
| 可选容器库 | `compose.yaml` | 只起本机 `postgres:17`，不连远端 |

根目录 `.env` 现在只有 Realtime 四项，没有 `DB_URL`。`dev.sh` 会 source 这个文件，缺省就落到上面的本机库。2026-12-05 用 `interview` / `interview_local` 执行 `select 1` 成功。

## 2. Demo：仍连远端的配置

### 2.1 Agent 仍是 Azure

文件：`interview-parctice-demo/agent/.env`

| 变量 | 当前值 |
|---|---|
| `AGENT_LLM_PROVIDER` | `azure` |
| `AGENT_LLM_BASE_URL` | `https://vccdevpublic.openai.azure.com/openai/v1` |
| `AGENT_LLM_MODEL` | `gpt-4.1-mini` |
| `AGENT_LLM_API_KEY` | Azure key，与仓库根目录 `model-info.md` 里的 `AZURE_OPENAI_API_KEY` 相同 |

读取位置：`agent/app/config.py`。请求位置：`agent/app/llm/client.py`。

`provider=azure` 时走 `api-key` 头，地址是 `{base}/chat/completions`。智谱要走 `provider=openai`：`Authorization: Bearer`，地址是 `{base}/chat/completions`。智谱的 base 应填到 `https://open.bigmodel.cn/api/paas/v4`，不要带 `/chat/completions`。

代码里只有一个 `AGENT_LLM_MODEL`。写计划、分类、澄清、追问、小节、截图、汇总、评分共用它。截图会把图片放进 `image_url`。

同一把智谱 key 今天的结果：

| 模型 | 纯文字 JSON | 带一张图的 JSON |
|---|---|---|
| `glm-4.6` | 成功 | 失败，`1210`，content.type 只允许 `text` |
| `glm-4.6v` | 成功 | 成功 |
| `glm-4.5-air`、`glm-4-flash` | 成功 | 未测看图 |
| `glm-4.7-flash`、`glm-4.6v-flash` | `429`，访问量过大 | 未测 |

不关思考时，`glm-4.6` 和 `glm-4.6v` 大约 1.7 秒就返回，但 `message.content` 是空的，正文在推理字段里。当前客户端只读 `content`，空内容会抛 `Model response content is empty`。请求里加上 `thinking.type=disabled` 后，`content` 才是 `{"ok":true}`。

所以只改 `.env` 不够。`agent/app/llm/client.py` 的请求体还要带：

```json
"thinking": {"type": "disabled"}
```

模型选 `glm-4.6v`。它同时能出 JSON 和看图。若改成 `glm-4.6`，出题可以，截图分析会在上游 400。

建议写成：

```bash
AGENT_LLM_PROVIDER=openai
AGENT_LLM_BASE_URL=https://open.bigmodel.cn/api/paas/v4
AGENT_LLM_API_KEY=<与根目录 .env 的 AZURE_REALTIME_API_KEY 相同>
AGENT_LLM_MODEL=glm-4.6v
AGENT_LLM_TEMPERATURE=0
```

key 已在 `interview-parctice-demo/.env`，前缀 `76b46576`。不要再写进新文件。

`AGENT_LLM_API_VERSION` 只在 Azure 旧路径使用。base 不以 `/openai/v1` 结尾、provider 又是 `openai` 时，客户端不会带它。

### 2.2 B2 Realtime 已经是智谱，模型可用，当前朗读路径不可用

文件：`interview-parctice-demo/.env`

| 变量 | 当前值 |
|---|---|
| `AZURE_REALTIME_ENDPOINT` | `wss://open.bigmodel.cn/api/paas/v4/realtime` |
| `AZURE_REALTIME_DEPLOYMENT` | `glm-realtime-flash` |
| `AZURE_REALTIME_API_VERSION` | 空 |
| `AZURE_REALTIME_API_KEY` | 智谱 key |

变量名仍带 `AZURE_`，后端按这个名字读。`AzureRealtimeWebSocketClient` 看到主机是 `bigmodel.cn` 时改用 `Authorization: Bearer`，模型名放进 `session.update`，不拼到 URL 上。`RealtimeSpeechChannel.sendGlmSessionUpdate()` 使用这个模型名，音色 `tongtong`，上行 `pcm16` 16 kHz，服务端 VAD 不自动接话。

今天用同一把 key、关掉系统代理后重测：

| 模型名 | `session.created` / `session.updated` | 按当前 Java `speak()` 念一句 | `greeting_config` 念同一句 |
|---|---|---|---|
| `glm-realtime-flash` | 成功 | `response.done` 完成，音频为 0，转写为空 | 有 PCM，转写就是原句 |
| `glm-realtime-air` | 成功 | 同样是空回复 | 未再测 |
| `glm-realtime` | 成功，这个名字也被接受 | 同样是空回复 | 未再测 |

当前 `speak()` 做的是：插入一条 assistant 文本，再 `response.create` 要求照读。这条在三个名字上都没有音频。把句子写进 `response.instructions`，或先插 user 文本再 `response.create`，也是空的。

能出声的是会话里的 `beta_fields.greeting_config`。开启后，`glm-realtime-flash` 把 “Hello, tell me about a project you led.” 合成出来，转写与原句一致，音频 base64 约 228088 字符。开场白可以靠它，第二句不能靠它，因为问候只在建连时说一次。

另测 `POST https://open.bigmodel.cn/api/paas/v4/audio/speech`，模型 `glm-tts`，音色 `tongtong`，同一句返回 `audio/pcm` 181600 字节，约 1.35 秒。这条 HTTP 合成现在没有接到 `speak()`。

因此：

- Realtime 模型有可以用的。本地 B2 继续用已经配好的 `glm-realtime-flash`。`glm-realtime-air` 也能建连，没有必要换。
- 听候选人：通道按 16 kHz PCM 送 `input_audio_buffer.append`，VAD 关闭自动回答。这次没有再送一段真实麦克风音频，听写是否稳定还要在页面上确认。
- 念后端定稿：现有 `speak()` 连上之后仍是无声。要本地听到题目，需要改朗读方式，例如接 `glm-tts`，或改成智谱当前能返回音频的事件。这一步还没做。

默认语音模式是 B1（`interview.speech.default-mode`）。B2 建连失败会降级到 B1。B1 没有 Azure Speech 凭据时，降级也会失败。本地调试要在页面上选 B2，并且接受“听可能通、念稿可能无声”，直到朗读路径改完。

### 2.3 B1 Azure Speech 没有凭据

`application.yml`：

```yaml
interview.azure.speech.key: ${AZURE_SPEECH_KEY:}
interview.azure.speech.region: ${AZURE_SPEECH_REGION:}
```

根目录 `.env` 没有这两项。`AzureSpeechSdkFactory.isConfigured()` 为 false，B1 在打开通道时失败。仓库里的 `model-info.md` 也没有 Speech key，只有 Realtime 和 Chat 的 Azure 资源：

- Realtime：`wss://xuan-maeyg2fb-westus3.openai.azure.com/.../gpt-realtime-2.1-mini`
- Chat：`https://vccdevpublic.openai.azure.com/`，部署 `gpt-4.1-mini`、`gpt-5.1`
- Embedding：`https://vccdev.openai.azure.com/`，这场 demo 不用

本地调试不需要把 B1 补回 Azure。语音走 B2 + 智谱。

### 2.4 参考文档还是旧模型

`issues/model-choice-2026-12-04.md` 写的是 `gpt-4.1-mini` 和 `gpt-realtime-2.1-mini`。那是 Azure 时期的选择，和现在的 `.env`、以及这次探活不一致。以本文为准。

## 3. 正式项目 vcc：113 在这里

demo 本地调试不要改这些文件。它们指向开发机 `172.31.7.113` 和一批 Azure 服务。

| 用途 | 位置 | 地址 |
|---|---|---|
| PostgreSQL | `vcc/public-server/vcc-public/src/main/resources/application-dev.yml`、`application-test.yml` | `DATABASE_URL_TEMPLATE: 172.31.7.113:5432`，库 `vcc`，schema `vcc_public_v2` 和 `common` |
| Redis Sentinel | 同上 | `172.31.7.113:26389` |
| 门户 API / WebSocket | `vcc/public-portal/src/config/proxy.js` | `http://172.31.7.113:8083/`、`http://172.31.7.113:8082` |
| 开发态页面根地址 | `vcc/public-portal/src/utils/index.js` | `http://172.31.7.113` |
| AI 服务 | `application-dev.yml` 的 `ai.server` | `http://172.31.7.113:8180` |
| SFTP | 同上 | `172.31.7.113:22` |
| GenAI 数据库和 Azure 模型 | `vcc/vcc-genai` | 运行时从配置中心读 `/vcc/DATABASE_URL_TEMPLATE` 和 `AZURE_OPENAI_*`。代码入口是 `app/api/dependencies.py`、`app/llm/azure_*.py` |
| Azure 部署名 | `vcc/vcc-genai/app/llm/config/azure_*.yaml` | `gpt-4.1-mini`、`gpt-5.1`、`gpt-4o`、embedding，端点同一套 `vccdevpublic` / `vccdev` |

`application-dev.yml` 里还有 Azure Blob、Service Bus、App Configuration 和登录相关地址。那些不是这场面试 demo 的本地依赖。

把 vcc 整个换成本机库和 GLM，要单独做：本机建 `vcc` 库和 schema、改 Sentinel、改门户代理，再改 GenAI 的 Azure 客户端。和 `./dev.sh` 起 demo 不是一件事。

## 4. 本地调试时的改动

已按第 0 节落地。当时的顺序是：

1. 数据库保持本机。可以在 demo 根 `.env` 写明，避免以后被别的环境变量盖掉：

```bash
DB_URL=jdbc:postgresql://127.0.0.1:5432/interview
DB_USER=interview
DB_PASSWORD=interview_local
FLYWAY_ENABLED=true
```

2. Agent 改成第 2.1 节的智谱配置。`client.py` 只在 `bigmodel.cn` 上关闭思考，避免切回 Azure 时多带字段。
3. Realtime 保持 `glm-realtime-flash`。`speak()` 没改，B2 念稿仍可能无声。
4. 根 `.env` 设置 `SPEECH_DEFAULT_MODE=B2`。不设这个变量时，默认仍是 B1。
5. 不改 `vcc/`。

重启 Agent 和后端后，新的 `.env` 才会生效。`dev.sh` 会把根 `.env` 导出给后端；Agent 自己读 `agent/.env`，进程环境变量优先于文件。
