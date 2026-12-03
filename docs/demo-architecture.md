# Demo 工程架构与目录结构

> 版本：v1.0（2026-12-03）
> 适用范围：模拟面试 demo 的前端、Java 后端、Python Agent 三端工程组织
>
> 协议与业务规则仍以 [`demo-implementation-contract.md`](./demo-implementation-contract.md) 为唯一真相。本文只定义仓库布局、部署形态和职责边界，不新增路由、字段或状态。

## 1. 目标

在唯一实现合同不变的前提下，把 demo 拆成三个可独立构建、独立启动、独立测试的工程：

- `backend/`：Java + Maven，唯一对浏览器暴露的业务入口；
- `frontend/`：React + Vite，构建产物由 nginx 托管；
- `agent/`：Python + FastAPI，仅内网被后端调用，无状态。

契约文件 `docs/demo-implementation-contract.md` 不随工程拆分而分叉。任何接口、枚举、字段或流程修改，仍先改合同，再改各端实现。

## 2. 架构决策

| 决策 | 结论 | 理由 |
|---|---|---|
| Agent 部署形态 | 独立 Python 服务，后端经内部 HTTP 调用 | 模型调用与提示词独立演进；后端仍是唯一业务决策方 |
| 语音通道位置 | 保留在 Java（B1/B2） | 40ms PCM 上行与 TTS 下行不能多一跳；`SpeechChannel` 语义已在合同第 10 节固定 |
| 前端形态 | React + Vite + TypeScript | 四屏状态机与音频队列需要模块化；`pcm-worklet.js` 仍独立加载 |
| Java 构建 | Maven 单模块 | demo 规模不需要 multi-module；目录即边界 |
| 部署拓扑 | nginx 同源托管 SPA 并反代 `/api`、`/ws` | 浏览器只连后端、不跨域，保持合同第 2 节边界 |
| Agent 状态 | 无状态、不写库、不持会话 | 重试、校验、降级、追问计数全部留在 Java，规则只有一处实现 |

### 2.1 明确不进 Python 的职责

- 文件解析（Tika）：留在 `backend/document`。
- 槽位编排、追问上限、澄清排除、收尾判定：留在 `backend/conversation`。
- hook 连续子串校验、敏感词校验、计划状态机、报告 3/2/1 校验、引用接地、总分计算：留在 `backend/plan`、`backend/report`。
- B1/B2 选择、降级、ticket、WebSocket：留在 `backend/speech`、`backend/realtime`。

Python 只接收一次请求、返回一份结构化 JSON；不重试、不判断业务终态。

## 3. 仓库总览

```text
interview-parctice-demo/
├── README.md                  # 三端启动方式一页说明
├── Makefile                   # dev-backend / dev-agent / dev-web / test / up
├── compose.yaml               # web(nginx) + backend + agent + db
├── .env.example               # 端口、模型、Azure、DB 变量样例
├── .gitignore
├── docs/                      # 规划文档与唯一实现合同
├── issues/
├── contracts/
│   ├── README.md
│   └── agent/v1/              # 合同第 7 节的可执行 JSON Schema
├── deploy/
│   ├── nginx.conf             # SPA fallback + /api + /ws 反代
│   └── .env.example
├── backend/
├── frontend/
└── agent/
```

`contracts/agent/v1/` 是合同第 7 节的可执行副本，不是第二套协议：Java DTO 测试与 Python pydantic 测试都以它为准，防止跨语言漂移。

## 4. backend/

Maven 单模块，按业务领域分包，不采用 controller/service/mapper 三层横切。

```text
backend/
├── pom.xml
├── mvnw / mvnw.cmd / .mvn/
├── Dockerfile
├── README.md
└── src/
    ├── main/
    │   ├── java/com/demo/interview/
    │   │   ├── InterviewApplication.java
    │   │   ├── common/
    │   │   │   ├── config/InterviewProperties.java   # 合同 3.2 全部配置项
    │   │   │   ├── error/ErrorCode.java              # 合同 5.1 错误码
    │   │   │   ├── error/ApiException.java
    │   │   │   ├── web/RequestIdFilter.java
    │   │   │   ├── web/GlobalExceptionHandler.java
    │   │   │   └── type/                             # 合同 3.1 枚举
    │   │   ├── document/                             # POST /documents/parse，Tika 内存解析
    │   │   ├── session/                              # api / domain / service / repository
    │   │   ├── plan/                                 # 异步生成、排槽、能力项抽取、校验
    │   │   ├── agent/                                # 对 Python 的唯一出口
    │   │   │   ├── AgentClient.java
    │   │   │   ├── AgentDtos.java
    │   │   │   └── AgentException.java
    │   │   ├── conversation/                         # 编排器、分类、转写、回合
    │   │   ├── speech/                               # 抽象 + b1 / b2 / audio
    │   │   ├── realtime/                             # 事件 WS、音频 WS、ticket
    │   │   └── report/                               # review、接地、小节、截图
    │   └── resources/
    │       ├── application.yml
    │       ├── application-local.yml
    │       └── db/migration/V1__init.sql             # 合同第 9 节六张表
    └── test/java/com/demo/interview/
        ├── plan/          # PlanValidatorTest、SlotPlannerTest
        ├── conversation/  # 追问上限、澄清不计分、无缺口不追问
        ├── speech/        # ChannelContractTest、FallbackTest
        ├── report/        # DemoReportBuilderTest、GroundingTest
        └── slice/         # 按合同第 12 节 S1-S5 打 tag
```

约束：

- 不设 `uploads/`，文件只在内存解析、不落盘。
- React 构建产物不进 Java jar；前端由 nginx 独立托管。
- `backend/agent` 只做 HTTP 转发与 DTO 映射，不写提示词、不拼模型地址。
- 数据库写入只发生在 backend；Python 服务不持有数据源。

## 5. frontend/

```text
frontend/
├── package.json
├── vite.config.ts        # /api、/ws 代理到 backend:8080，ws: true
├── tsconfig.json
├── index.html
├── Dockerfile            # 构建后交给 deploy/nginx.conf
├── public/
│   └── pcm-worklet.js    # 必须独立可加载，不能进 bundle
├── src/
│   ├── main.tsx
│   ├── App.tsx           # 按会话状态切四屏
│   ├── screens/          # SetupScreen / CheckScreen / InterviewScreen / ReviewScreen
│   ├── components/       # 跨屏共享的纯展示组件
│   ├── api/              # client、endpoints、合同 5/6/8 节 TS 类型
│   ├── transport/        # EventSocket、AudioSocket、tickets
│   ├── audio/            # micCheck、recorder、playerQueue、vad
│   ├── state/            # sessionStore 以服务端事件为唯一真相
│   ├── features/         # setup 上传回填、camera 截图、review 渲染
│   └── styles/
└── tests/
    ├── unit/             # vitest：状态归约、播放队列
    └── e2e/              # playwright：四屏主链路
```

约束：

- `pcm-worklet.js` 放 `public/`，通过 URL 加载，不参与打包。
- 页面不做业务决定：题数、追问、总分、模式全来自事件帧。
- 降采样按 `AudioContext.sampleRate` 降到 16kHz，不写死 48000。

## 6. agent/

FastAPI，无状态。

```text
agent/
├── pyproject.toml
├── uv.lock
├── Dockerfile
├── README.md
├── app/
│   ├── main.py              # 路由注册、requestId、统一错误体
│   ├── config.py            # 模型名、超时、并发；不含业务默认值
│   ├── api/routes/          # health、plan、dialogue、summary、report
│   ├── schemas/             # pydantic，合同第 7 节镜像
│   ├── prompts/             # 8 份提示词，是提示词的唯一存放处
│   ├── services/            # 每任务一个纯函数：输入 → 输出，无副作用
│   └── llm/client.py        # JSON mode、单次调用、超时、结构化错误
└── tests/
    ├── unit/
    └── contract/            # 用 contracts/agent/v1 校验输出形状
```

约束：

- 提示词只存在于 `agent/prompts/`；Java 与浏览器都不持有。
- 不实现业务重试，不判断 hook 是否对得上、引用是否接地。
- 生产不对外发布端口，只允许 backend 经 compose 内网访问。

## 7. 端口与启动拓扑

| 进程 | 端口 | 说明 |
|---|---:|---|
| nginx（web） | 9090 | 对外唯一入口；SPA fallback，`/api`、`/ws` 反代 backend |
| backend | 8080 | 仅内网，含 HTTP API 与两条 WebSocket |
| agent | 8000 | 仅内网，后端调用 |
| db | 5432 | backend 独占 |

开发态：`vite dev` 监听 5173，代理 `/api`、`/ws` 到 8080；生产态用户仍从 `http://localhost:9090/` 打开页面，与合同第 11 节一致。backend 在开发态的 9090 不再直接对外，避免与 nginx 冲突。

## 8. 与现有合同的差异

| 合同位置 | 原表述 | 本架构调整 |
|---|---|---|
| 第 2 节末 | Agent 在 backend 同一进程内完成 | 改为 backend 经内部 HTTP 调用 Python Agent；浏览器仍只连 backend |
| 第 7 节首段 | backend 统一设置模型、语言和 JSON response format | 业务超时预算与重试留在 backend；模型选择与 JSON mode 归 agent |
| 第 11 节 | 前端为静态三文件 | 改为 React + Vite；四屏、音频、字段约束不变，`pcm-worklet.js` 仍独立加载 |
| 第 13 节 | 迁移表未提工程结构 | 增加本文为目录结构的唯一出处 |

上述四处已同步进合同 v1.1 补充记录。其余章节（HTTP、WS、状态机、Agent JSON、report、B1/B2）不因工程拆分而改变。

## 9. 落地顺序

1. 三端空骨架能各自启动，`/healthz` 通，nginx 同源代理验证通过；
2. 按 S1 → S5 填功能：音频 WS → 计划 → 编排 → 报告 → B2；
3. 每一阶段仍以合同第 12 节验收为准，与工程结构无关。
