# backend · Java 服务

Spring Boot + Maven 单模块。承担 HTTP API、两条 WebSocket、B1/B2 语音通道、会话状态机、报告生成与引用接地。

```text
src/main/java/com/demo/interview/
├── common/        # 配置、错误码、请求 ID、枚举、ticket、事件
├── document/      # POST /documents/parse，Tika 内存解析
├── session/       # 会话创建/查询/开始/结束/Retry
├── plan/          # 异步计划生成、纯文本排槽、校验
├── agent/         # 调用 Python Agent 的唯一出口
├── conversation/  # 编排器、分类、追问、转写
├── speech/        # SpeechChannel 抽象 + b1/ + b2/ + audio/
├── realtime/      # 事件 WS、音频 WS、ticket
└── report/        # review、引用接地、小节汇总、截图
```

## 技术基线

- Spring Boot 4.0.7，编译目标 `--release 21`
- 本机使用 JDK 25 运行；Maven 3.9.11（wrapper 为 script-only，首次执行自动下载 Maven）
- PostgreSQL 17（本地 compose），Flyway 管理 `src/main/resources/db/migration`

## 构建与测试

```bash
cd backend
./mvnw -DskipTests package   # 编译 + 打包（编译目标 21）
./mvnw test                  # 单元/切片测试
```

如果本机 `java` 指向旧版本，请确保 `JAVA_HOME` 指向 JDK 25 后再执行 Maven。

## 本地启动

```bash
# 仓库根目录
cp .env.example .env         # 填写 POSTGRES_PASSWORD / DB_PASSWORD
make db-up                   # 仅启动 PostgreSQL
make backend-run             # 等价于 ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
curl http://localhost:8080/actuator/health
```

端口与连接串均来自环境变量：`SERVER_PORT`、`DB_URL`、`DB_USER`、`DB_PASSWORD`。
Azure 与 Agent 配置可留空；缺少凭据不影响启动与单测。

## 配置

`src/main/resources/application.yml` 承载合同 3.2 的全部 `interview.*` 默认值与内部容量参数；
`application-local.yml` 为 `local` profile 覆盖日志与数据源默认值，已加入 `.gitignore`，模板见
`application-local.yml.example`。真实地址与凭据只通过 `.env` 或环境变量注入。
本地依赖仅 PostgreSQL：`compose.yaml` 只包含 `postgres` 服务。连接既有数据库且库中已有表结构时，
设 `FLYWAY_ENABLED=false`。

合同：`docs/demo-implementation-contract.md`。目录说明：`docs/demo-architecture.md`。
