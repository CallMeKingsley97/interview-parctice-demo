# contracts · 可执行 schema

`agent/v1/` 存放合同第 7 节各次 Agent 调用的 JSON Schema，是跨语言实现的对表依据：

- Java：`backend/src/main/java/com/demo/interview/agent/AgentDtos.java` 对应的测试用它校验序列化结果；
- Python：`agent/tests/contract/` 用它校验 pydantic 输出。

这里不是第二套协议。字段、枚举或必填项变更，先改 `docs/demo-implementation-contract.md`，再同步本目录。
