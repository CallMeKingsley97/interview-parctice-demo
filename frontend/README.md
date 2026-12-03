# frontend · React 单页

Vite + TypeScript。四屏：录入、检查、面试、review。浏览器只连接后端。

四屏交互、文案和设计图取舍：[`docs/demo-frontend-implementation-plan.md`](../docs/demo-frontend-implementation-plan.md)。字段以实现合同第 5、6、8、11 节为准。

```text
src/
├── screens/       # 四个页面
├── components/    # 跨屏共享展示组件
├── api/           # 请求封装、错误码、合同 5/6/8 节类型
├── transport/     # 事件 WS、音频 WS、ticket
├── audio/         # 2 秒检查、PCM 采集、播放队列、VAD
├── state/         # 以服务端事件为唯一真相
├── features/      # setup / camera / review
└── styles/
```

启动：`npm run dev`（端口 5173，`/api`、`/ws` 代理到 8080）。
构建：`npm run build`，产物交给 `deploy/nginx.conf` 托管在 9090。
`public/pcm-worklet.js` 必须保持独立加载，不参与打包。
