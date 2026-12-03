# Demo 实现方案 · 前端摘要

> 版本：v1.0（2026-12-03）
> 本文是页面和浏览器能力摘要，不再定义 API、帧或 review 字段。
> 唯一实现合同：[`demo-implementation-contract.md`](./demo-implementation-contract.md)

## 1. 页面形态

React + Vite 单页应用，构建产物由 nginx 托管，默认 `http://localhost:9090/`。`pcm-worklet.js` 必须作为独立静态资源放在 `public/`，不进入 bundle。四屏固定为：录入 → 检查 → 面试 → 简化 review。浏览器只连接后端，不拼提示词、不保存模型地址或凭据。目录结构见 [`demo-architecture.md`](./demo-architecture.md)。

## 2. 四屏职责

### 录入

支持职位标题、可选公司、JD 文本、可选简历文本、至少一种题型和 B1/B2 意向。上传文件先调用后端解析，文本回填后允许用户修改。页面不排序题型、不生成问题。

### 检查

显示三条规则、设备列表、音量和 2 秒麦克风检查。开始按钮要求：已选设备、麦克风检查通过、后端 `planStatus=READY`。页面只显示计划状态，不预览计划正文。`INVALID_JOB` 回录入，`FAILED` 显示 Retry。

### 面试

显示职位、当前 AI 文本、用户临时/定稿转写、AI 状态、主问题进度、阶段、倒计时和服务端语音模式。深色文字是面试官输出，浅色文字是用户回答。圆球只在正在说时做波纹和旋转；正在听和处理中各用一套静止样式。进度分母是主问题数，追问不另占一格。右上角倒计时到 0 后保持 0:00，不自动切题。没有跳题、重复、暂停。没有 partial 也必须等待 final 正常推进。B1 使用本地 VAD 发送 `BARGE_IN`；B2 关闭本地 VAD，等待服务端 `speech_started`。打断后已显示的 AI 文本保留，只停止语音。摄像头打开时，右下角小窗可点到全屏；只按合同时刻上传截图，视频流不上传。

### review

只按后端返回数组长度渲染 headline、summary、总分、3 个维度、最多 2 条行动、最多 1 条改写和 1 句优势引用。回答小节只显示汇总段。截图总结单独成块，并作为总评附加段。页面不二次平均分、不补空维度、不画 Problem-solving、Communication、进步图或百分位。`reportStatus=EMPTY` 显示无可评估回答。

## 3. 音频处理

在“开始面试”点击回调中恢复 AudioContext。AudioWorklet 将设备采样率降为 PCM16 little-endian、16kHz、单声道、40ms/1280 bytes；麦克风检查流与正式面试流分开。播放按 `turnId + seq` 排队，新回合、打断或 `TTS_END` 时清空并静音。打断只清空播放队列，已经显示的面试官文字保留。

B1/B2 下行音频格式一致；B2 可能没有临时字幕，但不会没有定稿。完整帧结构、连接地址和事件顺序见统一合同第 6 节。

## 4. 前端不做的决定

页面不决定题数、题型顺序、追问上限、澄清是否评分、总分、引用正文、B2 降级或下一题。题号和倒计时用本场服务端值；demo 默认一场 15 分钟、4 道主问题。页面状态以服务端事件为准，`SPEECH_MODE` 的最后一帧覆盖创建响应中的意向模式。

## 5. 联调顺序

跟随后端 S1-S5：先做 PCM/字幕，再做计划三态和 start gating，再做播放/打断/结束，再接 review，最后接 B2 的禁用本地打断和降级徽标。所有字段以 [`demo-implementation-contract.md`](./demo-implementation-contract.md) 第 5、6、8、11 节为准。
