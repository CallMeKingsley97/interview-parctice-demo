# 设置页分开选择文字模型和 B2 线路

> 日期：2026-12-05
> 范围：`interview-parctice-demo`。不改 `vcc/`，不加表、不加列、不加 Flyway 脚本。
> 数据库继续用本机 `127.0.0.1:5432/interview`。B1 固定走 Azure Speech，没有第二套模型。

## 页面

设置页保留 B1 / B2，并增加两项。页面只提交 `local` 或 `remote`，密钥留在 `.env`。

| 选项 | 取值 | 生效范围 |
|---|---|---|
| 文字模型 | 本地智谱 `glm-4.6v`，或远端 Azure `gpt-4.1-mini` | 出题、追问、评分 |
| 听和念 | 本地智谱，或远端 Azure | 这一场的 STT/TTS。本地是智谱 Realtime 听加 `glm-tts` 念，远端 B2 是 Azure Realtime |

听和念选「本地智谱」时，B1 不可选，通讯方式固定为 B2。B1 的听和念只有 Azure Speech，本地没有这一路。文字模型仍单独选择，不跟着这条线变。听和念选远端、并且配了 `AZURE_SPEECH_KEY` 和 `AZURE_SPEECH_REGION` 时，才可以选 B1。没配这两项时，远端也只能用 B2。显式提交 `b2Profile=local` 且 `speechMode=B1` 返回 400。不传这两个字段时都是 `local`。

## 配置

现有变量继续表示本地。远端另用一组变量，启动时两套一起加载。

根目录 `.env`：

```bash
B2_REMOTE_ENDPOINT=wss://xuan-maeyg2fb-westus3.openai.azure.com/openai/v1/realtime?model=gpt-realtime-2.1-mini
B2_REMOTE_API_KEY=<model-info.md 里 realtime 的 key>
B2_REMOTE_DEPLOYMENT=
B2_REMOTE_API_VERSION=
```

`agent/.env`：

```bash
AGENT_LLM_REMOTE_PROVIDER=azure
AGENT_LLM_REMOTE_BASE_URL=https://vccdevpublic.openai.azure.com/openai/v1
AGENT_LLM_REMOTE_API_KEY=<model-info.md 的 AZURE_OPENAI_API_KEY>
AGENT_LLM_REMOTE_MODEL=gpt-4.1-mini
AGENT_LLM_REMOTE_API_VERSION=2024-10-21
```

`AZURE_SPEECH_KEY` 和 `AZURE_SPEECH_REGION` 不增加第二套。改完 `.env` 后重启一次。之后切换不再重启。

## 接口

`GET /api/v1/interview/speech-options` 增加 `textModel.local`、`textModel.remote`、`b2Profile.local`、`b2Profile.remote`。密钥为空则对应单选不可用。Agent 没有启动或没有远端文字模型时，`textModel.remote` 为 false。

创建会话接受可选的 `textModel`、`b2Profile`。选了未配齐的远端返回 400。生效模式是 B1 时不检查 B2 线路。

选择写入已有的 `interview_session.config_snapshot`，键为 `textModel` 和 `b2Profile`。旧会话没有这两个键时按 `local` 读。

## 运行时

调 Agent 时带 `X-Model-Profile: local|remote`。没有这个头时用本地。Agent 启动时建两个客户端，按头选用。出题发生在 WebSocket 连上之前，所以以 `config_snapshot` 为准。

B2 打开通道时按 `b2Profile` 取出地址、密钥和模型名。主机名仍决定念稿：

- `bigmodel.cn`：听走 Realtime，念走 `glm-tts`，失败不降到 B1。
- Azure：听和念都走 Azure Realtime。有 Speech 凭据时，失败仍可降到 B1。

## 不改

- `DB_URL` 和表结构
- `vcc/`
- B1 的 Azure Speech 代码
- Azure 的 `response.instructions`
- 智谱的 `glm-tts` 实现
