/** Static prompts for the three sample roles. Not loaded from the network. */

export type CueKind = "behavioural" | "technical";

export type CuePrompt = {
  kind: CueKind;
  en: string;
  zh: string;
};

export type CueDeck = {
  id: "ux" | "rnd" | "delivery" | "data" | "frontend" | "backend" | "ai";
  prompts: CuePrompt[];
};

const ux: CueDeck = {
  id: "ux",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time stakeholders wanted different things from the same journey.",
      zh: "说一次各方对同一条用户路径要的东西不一样。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you defended a design with evidence, not with taste.",
      zh: "说一次你用证据而不是口味去守一个设计决定。",
    },
    {
      kind: "behavioural",
      en: "Walk me through a project: the user problem, what you tried, and what actually shipped.",
      zh: "讲一个项目：用户的问题、你试过什么、最后上线了什么。",
    },
    {
      kind: "technical",
      en: "How would you approach the first 90 days in a product you have not designed before?",
      zh: "一个你没设计过的产品，入职前 90 天你会怎么做？",
    },
    {
      kind: "technical",
      en: "How do you decide a design is ready to hand to engineering?",
      zh: "你怎么判断一个设计可以交给工程做了？",
    },
    {
      kind: "technical",
      en: "What do you do when a decision is due and you cannot talk to users first?",
      zh: "决定必须做了，但来不及找用户。你怎么办？",
    },
    {
      kind: "technical",
      en: "How do you choose what to test with users when you only have time for one round?",
      zh: "只有一轮用户测试的时间，你选测什么？",
    },
  ],
};

const rnd: CueDeck = {
  id: "rnd",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time a test failed and you had to decide whether the design could still be released.",
      zh: "说一次测试没过，你要判断这个设计还能不能放行。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time the lab result and the design expectation did not match.",
      zh: "说一次实验室结果和设计预期对不上。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to keep a test plan moving across design, lab, and production.",
      zh: "说一次你要让设计、实验室和生产按同一份测试计划往前走。",
    },
    {
      kind: "technical",
      en: "What is the difference between checking a design against its specification and checking it in real use?",
      zh: "按规格核对设计，和在真实使用里核对，差在哪里？",
    },
    {
      kind: "technical",
      en: "How do you turn one requirement into a test that another engineer can mark pass or fail?",
      zh: "怎么把一条要求写成别人也能判通过或失败的测试？",
    },
    {
      kind: "technical",
      en: "You can only run a few trials. How do you set up a design of experiments?",
      zh: "只能做很少几次试验。实验设计怎么排？",
    },
    {
      kind: "technical",
      en: "What has to be in a test plan before the lab starts: method, equipment, and the acceptance line?",
      zh: "实验室开工前，测试计划里方法、设备和合格线必须写清什么？",
    },
  ],
};

const delivery: CueDeck = {
  id: "delivery",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time the customer asked for work that was outside the agreed scope.",
      zh: "说一次客户要的东西超出了已经说好的范围。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time engineering and the customer disagreed on what done meant.",
      zh: "说一次工程和客户对“做完”的理解不一致。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to keep a delivery on track after the estimate changed.",
      zh: "说一次估算变了，你还是把交付按住了。",
    },
    {
      kind: "technical",
      en: "How do you run discovery before you write a technical proposal?",
      zh: "写技术方案之前，需求摸底怎么做？",
    },
    {
      kind: "technical",
      en: "How do you write a proposal so the people who deliver it can build what was sold?",
      zh: "方案怎么写，后面交付的人才能做出卖掉的东西？",
    },
    {
      kind: "technical",
      en: "A proof of concept has no success criteria. What do you settle before it starts?",
      zh: "概念验证没有成功标准。开工前你先定下什么？",
    },
    {
      kind: "technical",
      en: "How do you record a change request so it does not quietly rewrite the plan?",
      zh: "变更请求怎么记，才不会悄悄把计划改掉？",
    },
  ],
};

const data: CueDeck = {
  id: "data",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time a data pipeline was late or wrong, and how you found the break.",
      zh: "说一次数据管道迟到或算错了，你怎么找到断点。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time two teams needed the same data in different shapes.",
      zh: "说一次两个团队要同一份数据，但形状不一样。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to hold a milestone while a pipeline was still unstable.",
      zh: "说一次管道还不稳，你仍要守住一个里程碑。",
    },
    {
      kind: "technical",
      en: "When do you build a batch pipeline, and when do you build a stream?",
      zh: "什么时候做批处理管道，什么时候做流处理？",
    },
    {
      kind: "technical",
      en: "How would you lay out a cloud data lake and the models that sit on it?",
      zh: "云上数据湖和上面的数据模型，你会怎么分层？",
    },
    {
      kind: "technical",
      en: "A Spark job is slow because one partition is much larger than the others. What do you check?",
      zh: "一个 Spark 任务慢，是因为某个分区特别大。你先查什么？",
    },
    {
      kind: "technical",
      en: "How do you make a pipeline safe to run again after it fails halfway?",
      zh: "管道跑到一半失败了，怎么让它能安全重跑？",
    },
  ],
};

const frontend: CueDeck = {
  id: "frontend",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time the design changed after you had already built the page.",
      zh: "说一次页面已经做出来了，设计又改了。你怎么处理的？",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time acceptance testing found a problem you had to fix before launch.",
      zh: "说一次验收测试查出问题，你在上线前把它修好了。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you and a designer disagreed on what the page should do.",
      zh: "说一次你和设计师对页面该怎么做意见不一致。",
    },
    {
      kind: "technical",
      en: "How do you make one page work on a narrow phone and a wide desktop?",
      zh: "同一页怎么同时适应窄屏手机和宽屏桌面？",
    },
    {
      kind: "technical",
      en: "What do you check before you call a page ready for acceptance testing?",
      zh: "你觉得一页可以拿去验收之前，会先查什么？",
    },
    {
      kind: "technical",
      en: "How do you keep a CMS page from breaking when an editor changes the text or images?",
      zh: "编辑改了文字或图片之后，怎么让 CMS 页面不散掉？",
    },
    {
      kind: "technical",
      en: "A page feels slow because of banners and images. What do you change first?",
      zh: "页面因为横幅和图片变慢了。你先改哪一步？",
    },
  ],
};

const backend: CueDeck = {
  id: "backend",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time an API got slow and you found the cause.",
      zh: "说一次接口变慢，你是怎么找到原因的。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time two callers needed the same API to behave differently.",
      zh: "说一次两个调用方要同一个接口做不一样的事。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time a retry or a timeout made a write happen twice.",
      zh: "说一次重试或超时让一次写入发生了两遍。",
    },
    {
      kind: "technical",
      en: "How do you design an HTTP API so a client can retry it safely?",
      zh: "怎么设计一个客户端可以安全重试的 HTTP 接口？",
    },
    {
      kind: "technical",
      en: "When do you add a database index, and when do you leave it off?",
      zh: "什么时候加数据库索引，什么时候不加？",
    },
    {
      kind: "technical",
      en: "How do caching and asynchronous work change what the caller waits for?",
      zh: "缓存和异步处理会怎样改变调用方要等的东西？",
    },
    {
      kind: "technical",
      en: "The cache is empty and every request hits the database at once. What do you do?",
      zh: "缓存空了，请求同时打到数据库上。你怎么办？",
    },
  ],
};

const ai: CueDeck = {
  id: "ai",
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time an assistant answered confidently and was wrong.",
      zh: "说一次助手答得很肯定，但答案是错的。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time people wanted the model to know documents it had never seen.",
      zh: "说一次别人希望模型知道它没见过的文档。",
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to show that an answer came from a source, not from the model guessing.",
      zh: "说一次你必须证明答案来自资料，而不是模型在猜。",
    },
    {
      kind: "technical",
      en: "Walk through a retrieval pipeline from documents to an answer.",
      zh: "从文档到答案，把检索这条链路走一遍。",
    },
    {
      kind: "technical",
      en: "When do you retrieve from documents, and when do you fine-tune instead?",
      zh: "什么时候从文档里检索，什么时候改去微调？",
    },
    {
      kind: "technical",
      en: "Why combine keyword search with vector search, and where does a reranker sit?",
      zh: "为什么关键词检索要和向量检索一起用？重排放在哪一步？",
    },
    {
      kind: "technical",
      en: "The right passage was retrieved, but the answer is still wrong. How do you separate retrieval from generation?",
      zh: "正确段落已经检索到了，答案还是错的。怎么把检索问题和生成问题分开？",
    },
  ],
};

const byPreset: Record<string, CueDeck> = {
  "TC-01": rnd,
  "TC-02": delivery,
  "TC-03": data,
  "TC-04": frontend,
  "TC-05": backend,
  "TC-06": ai,
};

export function cueDeck(presetId: string, jobTitle: string): CueDeck | null {
  const preset = byPreset[presetId];
  if (preset) return preset;
  const title = jobTitle.trim().toLowerCase();
  if (!title) return null;
  if (title.includes("ux") || title.includes("user experience") || title.includes("用户体验")) return ux;
  if (title.includes("test engineer") || title.includes("r&d") || title.includes("研发测试")) return rnd;
  if (title.includes("solution delivery") || title.includes("delivery partner") || title.includes("方案交付")) return delivery;
  if (title.includes("data engineer") || title.includes("数据")) return data;
  if (/\bfront[- ]?end\b/.test(title) || title.includes("前端")) return frontend;
  if (/\bback[- ]?end\b/.test(title) || title.includes("后端")) return backend;
  if (/\bai\b/.test(title) || title.includes("llm") || title.includes("machine learning")) return ai;
  return null;
}
