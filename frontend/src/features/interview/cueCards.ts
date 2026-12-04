/** Static prompts for the sample roles. Not loaded from the network. */

export type CueKind = "behavioural" | "technical";

export type CueLines = {
  en: string;
  zh: string;
};

export type CuePrompt = {
  kind: CueKind;
  en: string;
  zh: string;
  answer: CueLines;
};

export type CueDeck = {
  id: "ux" | "rnd" | "delivery" | "data" | "frontend" | "backend" | "ai";
  intro: [CueLines, CueLines, CueLines];
  prompts: CuePrompt[];
};

const ux: CueDeck = {
  id: "ux",
  intro: [
    {
      en: "Name your current design role and the product you own. Say that you decide from user evidence. Leave the product name blank.",
      zh: "说出你现在的设计角色和负责的产品，并说明你用用户证据做决定。产品名留空。",
    },
    {
      en: "One shipped journey: the user problem, what you tried, and what reached users. Leave the result number blank.",
      zh: "一件已经上线的路径：用户的问题、你试过什么、用户最后用到了什么。结果数字留空。",
    },
    {
      en: "Close on a journey in this role that you have not designed, and what you would learn before changing it.",
      zh: "收到这个岗位里一条你还没设计过的路径，以及你打算先弄清什么再改。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time stakeholders wanted different things from the same journey.",
      zh: "说一次各方对同一条用户路径要的东西不一样。",
      answer: {
        en: "Situation: one journey, and two groups wanted different outcomes.\nYour part: you owned the decision.\nAction: name the conflict, the evidence you used, and what you cut.\nResult: leave a blank for what users could then finish.",
        zh: "情境：同一条路径上，两组人要的结果不一样。\n你负责：这个决定是你做的。\n动作：点出冲突，说出你用的证据，以及你砍掉了什么。\n结果：留空，填用户后来能完成的那一步。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you defended a design with evidence, not with taste.",
      zh: "说一次你用证据而不是口味去守一个设计决定。",
      answer: {
        en: "Situation: a review where taste was about to win.\nYour part: you held the decision.\nAction: name the evidence, what it contradicted, and what you kept.\nResult: leave a blank for what changed in the design or the measure.",
        zh: "情境：一次评审里，口味快要盖过证据。\n你负责：你守住了这个决定。\n动作：说出证据、它反驳了什么、你保留了什么。\n结果：留空，填设计或指标后来的变化。",
      },
    },
    {
      kind: "behavioural",
      en: "Walk me through a project: the user problem, what you tried, and what actually shipped.",
      zh: "讲一个项目：用户的问题、你试过什么、最后上线了什么。",
      answer: {
        en: "Situation: name the user problem in one sentence.\nYour part: say which piece you owned.\nAction: what you tried, what you dropped, and what shipped.\nResult: leave a blank for the change users actually got.",
        zh: "情境：用一句话写出用户的问题。\n你负责：你负责哪一段。\n动作：试过什么、放弃了什么、上线了什么。\n结果：留空，填用户那边的变化。",
      },
    },
    {
      kind: "technical",
      en: "How would you approach the first 90 days in a product you have not designed before?",
      zh: "一个你没设计过的产品，入职前 90 天你会怎么做？",
      answer: {
        en: "Conclusion: learn the current journey before you redesign it.\nWhen: the product is one you have not designed.\nTradeoff: a small fix you can ship while you are still learning, against a redesign you cannot defend yet.",
        zh: "结论：先摸清现在的路径，再改设计。\n适用：一个你没设计过的产品。\n取舍：一边学一边能上线的小改，对上你还辩护不了的重做。",
      },
    },
    {
      kind: "technical",
      en: "How do you decide a design is ready to hand to engineering?",
      zh: "你怎么判断一个设计可以交给工程做了？",
      answer: {
        en: "Conclusion: hand it over when an engineer can build one path without guessing.\nWhen: the states, the empty case, and the edge you already decided are written down.\nTradeoff: more polish on the happy path, against an error state that engineering would have to invent.",
        zh: "结论：工程师不用猜就能做出一条路径时，就可以交。\n适用：状态、空态、你已经定过的边界都写下来了。\n取舍：把顺利路径再磨细，对上没写清的错误状态让工程自己补。",
      },
    },
    {
      kind: "technical",
      en: "What do you do when a decision is due and you cannot talk to users first?",
      zh: "决定必须做了，但来不及找用户。你怎么办？",
      answer: {
        en: "Conclusion: decide from the closest evidence you already have, and write down what you did not check.\nWhen: the date is fixed and a user session will miss it.\nTradeoff: waiting for a better sample, against a narrow decision you can reverse.",
        zh: "结论：用手头最接近的证据做决定，并写明你没核实的部分。\n适用：日期已经定了，用户访谈来不及。\n取舍：再等一个更好的样本，对上先做一个能收回的窄决定。",
      },
    },
    {
      kind: "technical",
      en: "How do you choose what to test with users when you only have time for one round?",
      zh: "只有一轮用户测试的时间，你选测什么？",
      answer: {
        en: "Conclusion: test the step where a wrong design is most expensive to undo.\nWhen: you only have one session.\nTradeoff: covering more of the journey lightly, against going deep on the one step that blocks the task.",
        zh: "结论：测那个设计错了最难收回的步骤。\n适用：只有一轮时间。\n取舍：把整条路径都浅浅盖到，对上把挡住任务的那一步测深。",
      },
    },
  ],
};

const rnd: CueDeck = {
  id: "rnd",
  intro: [
    {
      en: "Name your current verification role and the design you are responsible for. Say that you own the test plan and the pass line. Leave the product name blank.",
      zh: "说出你现在的验证角色和负责的设计，以及测试计划和合格线是你定的。产品名留空。",
    },
    {
      en: "One result: a failed test, or a plan another engineer could mark. Name the method and the acceptance line. Leave the number blank.",
      zh: "一件结果：一次没过的测试，或一份别人也能判的计划。点出方法和合格线。数字留空。",
    },
    {
      en: "Close on this role: few trials, a lab that can run without you, and a release call that follows the evidence.",
      zh: "收到这个岗位：试验次数很少、实验室可以照计划独立做、放行跟证据走。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time a test failed and you had to decide whether the design could still be released.",
      zh: "说一次测试没过，你要判断这个设计还能不能放行。",
      answer: {
        en: "Situation: a test missed the acceptance line and a release decision was due.\nYour part: you owned the call on whether the design could still go.\nAction: check the method and the equipment before you blame the design, then name the evidence you used.\nResult: leave a blank for release or hold, and what changed in the design or the plan.",
        zh: "情境：测试没到合格线，放行决定等着做。\n你负责：能不能放，是你判断的。\n动作：先核对方法和设备，再决定是不是设计的问题，并说出你用的证据。\n结果：留空，填放行还是拦住，以及设计或计划改了什么。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time the lab result and the design expectation did not match.",
      zh: "说一次实验室结果和设计预期对不上。",
      answer: {
        en: "Situation: the lab number and the design expectation disagreed.\nYour part: you had to say which one the plan should follow.\nAction: name the gap, what you rechecked, and what you changed in the design or the test.\nResult: leave a blank for the number that finally lined up, or the expectation you revised.",
        zh: "情境：实验室的数和设计预期对不上。\n你负责：计划该跟哪一边，由你说。\n动作：点出差距、你复核了什么、设计或测试改了哪一处。\n结果：留空，填最后对齐的那个数，或你改掉的那条预期。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to keep a test plan moving across design, lab, and production.",
      zh: "说一次你要让设计、实验室和生产按同一份测试计划往前走。",
      answer: {
        en: "Situation: design, lab, and production were not on the same plan.\nYour part: you kept one list that everyone marked against.\nAction: name the handoff that slipped, and what you wrote so the next group could continue.\nResult: leave a blank for the milestone that held.",
        zh: "情境：设计、实验室和生产不在同一份计划上。\n你负责：你守的是那份大家一起打勾的计划。\n动作：点出卡住的交接，以及你写下什么让下一组能接着做。\n结果：留空，填守住的那个里程碑。",
      },
    },
    {
      kind: "technical",
      en: "What is the difference between checking a design against its specification and checking it in real use?",
      zh: "按规格核对设计，和在真实使用里核对，差在哪里？",
      answer: {
        en: "Conclusion: a spec check asks whether the design meets the written line. A use check asks whether that line still holds in real conditions.\nWhen: both belong in the plan, and they can pass on different days.\nTradeoff: closing the spec gap first, against finding a use condition the spec never named.",
        zh: "结论：对规格，是看设计有没有达到写下的那条线。对真实使用，是看这条线在实际条件下还站不站得住。\n适用：两样都要写进计划，而且可能不是同一天通过。\n取舍：先补规格上的缺口，对上先找规格没写到的使用条件。",
      },
    },
    {
      kind: "technical",
      en: "How do you turn one requirement into a test that another engineer can mark pass or fail?",
      zh: "怎么把一条要求写成别人也能判通过或失败的测试？",
      answer: {
        en: "Conclusion: write the method, the equipment, the input, and one line another person can mark pass or fail.\nWhen: the requirement is still a sentence and the lab has not started.\nTradeoff: a richer description of the design, against a line so vague that two engineers would mark it differently.",
        zh: "结论：写下方法、设备、输入，以及另一人能判通过或失败的那一条线。\n适用：要求还是一句话，实验室还没开工。\n取舍：把设计描述写得很全，对上那条线含糊到两个人会判出不同结果。",
      },
    },
    {
      kind: "technical",
      en: "You can only run a few trials. How do you set up a design of experiments?",
      zh: "只能做很少几次试验。实验设计怎么排？",
      answer: {
        en: "Conclusion: spend the few trials on the factors that can move the acceptance line, and hold the rest fixed.\nWhen: you cannot run a full matrix.\nTradeoff: learning one more factor, against repeating a trial so the result is not a single noisy point.",
        zh: "结论：把很少的几次试验花在会挪动合格线的因素上，其余保持不动。\n适用：做不了完整的因子组合。\n取舍：多学一个因素，对上把一次试验再做一遍，避免结果只是一个噪声点。",
      },
    },
    {
      kind: "technical",
      en: "What has to be in a test plan before the lab starts: method, equipment, and the acceptance line?",
      zh: "实验室开工前，测试计划里方法、设备和合格线必须写清什么？",
      answer: {
        en: "Conclusion: the lab starts only when the method, the equipment, and the acceptance line are written.\nWhen: people, fixtures, and time are about to be booked.\nTradeoff: starting early to save a day, against a run that cannot be marked because the line was never set.",
        zh: "结论：方法、设备和合格线写清了，实验室才开工。\n适用：人、夹具和时间马上要定下去。\n取舍：早一天开工，对上跑完了却没法判，因为合格线从没写过。",
      },
    },
  ],
};

const delivery: CueDeck = {
  id: "delivery",
  intro: [
    {
      en: "Name your current delivery role. Say that you connect discovery, the proposal, and the work that gets built. Leave the client name blank.",
      zh: "说出你现在的交付角色，以及摸底、方案和最后做出来的东西是你串起来的。客户名留空。",
    },
    {
      en: "One result: a scope you held, or a proposal the delivery team could build. Name what done meant. Leave the number blank.",
      zh: "一件结果：你守住的范围，或一份交付团队能照着做的方案。点出“做完”指什么。数字留空。",
    },
    {
      en: "Close on this role: discovery before the proposal, and a change request that does not quietly rewrite the plan.",
      zh: "收到这个岗位：方案之前先摸底，变更请求不能悄悄把计划改掉。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time the customer asked for work that was outside the agreed scope.",
      zh: "说一次客户要的东西超出了已经说好的范围。",
      answer: {
        en: "Situation: the customer asked for work past the agreed scope.\nYour part: you owned the boundary of what was sold.\nAction: restate the agreed line, name the new ask, and say whether it waited or became a change.\nResult: leave a blank for what stayed in the plan and what moved out.",
        zh: "情境：客户要的东西超出了已经说好的范围。\n你负责：卖掉的那条边界是你守的。\n动作：复述说好的线，点出新要求，并说明它是等一等还是变成变更。\n结果：留空，填计划里留下什么、移出去什么。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time engineering and the customer disagreed on what done meant.",
      zh: "说一次工程和客户对“做完”的理解不一致。",
      answer: {
        en: "Situation: engineering and the customer used different meanings of done.\nYour part: you had to make one meaning stick for the delivery.\nAction: put both meanings on the table, pick the evidence that decides it, and write the line they both use.\nResult: leave a blank for the acceptance that unblocked the work.",
        zh: "情境：工程和客户对“做完”各有一个意思。\n你负责：交付要用同一个意思，这件事你来定。\n动作：把两个意思都摆出来，选出用来判定的证据，写下双方共用的那条线。\n结果：留空，填把工作放开的那条验收。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to keep a delivery on track after the estimate changed.",
      zh: "说一次估算变了，你还是把交付按住了。",
      answer: {
        en: "Situation: the estimate moved and the delivery date was still standing.\nYour part: you kept the plan honest without dropping the milestone in silence.\nAction: name what changed in the estimate, what you cut or reordered, and who agreed.\nResult: leave a blank for the milestone that held, or the date you reset in the open.",
        zh: "情境：估算变了，交付日期还立在那里。\n你负责：你让计划保持诚实，而不是悄悄丢掉里程碑。\n动作：点出估算变在哪、你砍掉或重排了什么、谁同意的。\n结果：留空，填守住的里程碑，或你公开改掉的日期。",
      },
    },
    {
      kind: "technical",
      en: "How do you run discovery before you write a technical proposal?",
      zh: "写技术方案之前，需求摸底怎么做？",
      answer: {
        en: "Conclusion: write what the customer must be able to do, what is out of scope, and what would count as done, before you describe a solution.\nWhen: a proposal is about to be written and those three lines are still missing.\nTradeoff: a faster proposal with a familiar architecture, against a proposal that sells work the delivery team cannot recognise.",
        zh: "结论：先写下客户必须能做的事、范围之外是什么、怎样算做完，再写方案。\n适用：方案快要动笔，这三行还是空的。\n取舍：用熟悉的架构把方案写快，对上一份交付团队认不出自己要做什么的方案。",
      },
    },
    {
      kind: "technical",
      en: "How do you write a proposal so the people who deliver it can build what was sold?",
      zh: "方案怎么写，后面交付的人才能做出卖掉的东西？",
      answer: {
        en: "Conclusion: a proposal names the outcome, the boundary, and the pieces the delivery team will actually build.\nWhen: the people who sell it are not the people who build it.\nTradeoff: language that helps the customer agree, against language so loose that delivery has to invent the work.",
        zh: "结论：方案要写出结果、边界，以及交付团队真正要做的那些块。\n适用：卖方案的人和做方案的人不是同一批。\n取舍：让客户容易点头的说法，对上松到交付得自己发明工作内容的说法。",
      },
    },
    {
      kind: "technical",
      en: "A proof of concept has no success criteria. What do you settle before it starts?",
      zh: "概念验证没有成功标准。开工前你先定下什么？",
      answer: {
        en: "Conclusion: set the question the proof must answer, the evidence that answers it, and the date you will stop.\nWhen: someone wants a proof of concept and has not said what success is.\nTradeoff: starting to learn sooner, against a demo that cannot be marked pass or fail.",
        zh: "结论：先定概念验证要回答的问题、用来回答的证据，以及到哪一天停。\n适用：有人要做概念验证，却没说成功是什么。\n取舍：早点动手学，对上一次没法判通过或失败的演示。",
      },
    },
    {
      kind: "technical",
      en: "How do you record a change request so it does not quietly rewrite the plan?",
      zh: "变更请求怎么记，才不会悄悄把计划改掉？",
      answer: {
        en: "Conclusion: record the ask, the impact on scope and date, and the decision, in the same place as the plan.\nWhen: a request arrives after the plan is already agreed.\nTradeoff: agreeing in the meeting to keep the relationship, against a plan that no longer matches what was sold.",
        zh: "结论：把请求、对范围和日期的影响、以及决定，记在和计划同一处。\n适用：计划已经说好之后，请求才来。\n取舍：会上先答应以维持关系，对上一份和卖掉的东西对不上的计划。",
      },
    },
  ],
};

const data: CueDeck = {
  id: "data",
  intro: [
    {
      en: "Name the kind of pipeline you own now: batch, stream, or both. Say what breaks if it is late or wrong. Leave the platform name blank.",
      zh: "说出你现在负责的管道是批处理、流处理，还是两种都有，以及它迟到或算错会坏掉什么。平台名留空。",
    },
    {
      en: "One result: a break you found, or a pipeline you made safe to run again. Leave the volume and the number blank.",
      zh: "一件结果：你找到的一个断点，或一条你做成可以重跑的管道。数据量和数字留空。",
    },
    {
      en: "Close on this role: a cloud data lake, shared models, and the choice between batch and stream.",
      zh: "收到这个岗位：云上的数据湖、共用的数据模型，以及批处理和流处理怎么选。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time a data pipeline was late or wrong, and how you found the break.",
      zh: "说一次数据管道迟到或算错了，你怎么找到断点。",
      answer: {
        en: "Situation: a pipeline was late, or the number was wrong.\nYour part: you owned finding the break.\nAction: name where you looked first, what you compared, and the step that was actually wrong.\nResult: leave a blank for what was late or wrong, and what held after the fix.",
        zh: "情境：管道迟到了，或者数是错的。\n你负责：找到断点是你的事。\n动作：先查哪里、拿什么对比、真正错的是哪一步。\n结果：留空，填迟到或算错的是什么，修好之后什么稳住了。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time two teams needed the same data in different shapes.",
      zh: "说一次两个团队要同一份数据，但形状不一样。",
      answer: {
        en: "Situation: two teams needed the same data in different shapes.\nYour part: you owned the model they both read from.\nAction: name the shared shape, what each team still transformed, and what you refused to split.\nResult: leave a blank for the data set that stayed one source.",
        zh: "情境：两个团队要同一份数据，形状不一样。\n你负责：他们共同读取的那个模型是你定的。\n动作：点出共用的形状、各团队还自己转了什么、你拒绝拆成两份的是什么。\n结果：留空，填仍然只有一个来源的那份数据。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to hold a milestone while a pipeline was still unstable.",
      zh: "说一次管道还不稳，你仍要守住一个里程碑。",
      answer: {
        en: "Situation: a milestone was due and the pipeline was still unstable.\nYour part: you had to say what could be promised.\nAction: name the failure you could still hit, what you held back, and what you told the other team.\nResult: leave a blank for the milestone you kept, or the one you moved in the open.",
        zh: "情境：里程碑到了，管道还不稳。\n你负责：什么能承诺，由你说。\n动作：点出仍可能撞上的失败、你按住没放的部分、你告诉另一个团队的话。\n结果：留空，填你守住的里程碑，或你公开挪走的那个。",
      },
    },
    {
      kind: "technical",
      en: "When do you build a batch pipeline, and when do you build a stream?",
      zh: "什么时候做批处理管道，什么时候做流处理？",
      answer: {
        en: "Conclusion: use batch when the result can wait for a complete window. Use a stream when a late row changes a decision that cannot wait.\nWhen: you are choosing before the pipeline exists.\nTradeoff: a simpler batch job, against a stream you must keep ordered and safe to run again.",
        zh: "结论：结果可以等一个完整窗口，就用批处理。晚到的一行会改变一个不能等的决定，就用流处理。\n适用：管道还没有，你正在选。\n取舍：更简单的批处理，对上必须保持顺序、失败后还能重跑的流处理。",
      },
    },
    {
      kind: "technical",
      en: "How would you lay out a cloud data lake and the models that sit on it?",
      zh: "云上数据湖和上面的数据模型，你会怎么分层？",
      answer: {
        en: "Conclusion: land the raw data once, then build the shared models that downstream teams actually query.\nWhen: more than one team will read the lake.\nTradeoff: letting each team model its own copy, against one model you have to change carefully when a source changes.",
        zh: "结论：原始数据落一次，再做出各团队真正查询的共用模型。\n适用：不止一个团队会读这个湖。\n取舍：让每个团队复制一份自己建模，对上源头一变你就得小心改的那一个模型。",
      },
    },
    {
      kind: "technical",
      en: "A Spark job is slow because one partition is much larger than the others. What do you check?",
      zh: "一个 Spark 任务慢，是因为某个分区特别大。你先查什么？",
      answer: {
        en: "Conclusion: find the key that made one partition huge, then split that key or give it its own path.\nWhen: the job is slow and one task runs far longer than the others.\nTradeoff: adding partitions everywhere, against fixing the one key that actually skews.",
        zh: "结论：先找到把一个分区撑大的那个键，再拆开这个键，或给它单独一条路径。\n适用：任务慢，而且有一个任务比其他的久得多。\n取舍：到处增加分区，对上只修真正倾斜的那一个键。",
      },
    },
    {
      kind: "technical",
      en: "How do you make a pipeline safe to run again after it fails halfway?",
      zh: "管道跑到一半失败了，怎么让它能安全重跑？",
      answer: {
        en: "Conclusion: a rerun must skip work that already succeeded, and must not write the same result twice.\nWhen: the pipeline can stop after a partial write.\nTradeoff: always recomputing from the start, against checkpoints that are fast but can hide a duplicate write.",
        zh: "结论：重跑要跳过已经成功的部分，并且不能把同一结果再写一遍。\n适用：管道可能在写到一半时停住。\n取舍：每次从头重算，对上很快的检查点，却把重复写入藏起来。",
      },
    },
  ],
};

const frontend: CueDeck = {
  id: "frontend",
  intro: [
    {
      en: "Name the pages you build now, and that they have to match a design on a phone and on a desktop. Leave the site name blank.",
      zh: "说出你现在做的页面，以及它们要在手机和桌面上都符合设计。站点名留空。",
    },
    {
      en: "One result: a page or a banner you took through acceptance. Say what you checked before you called it ready. Leave the number blank.",
      zh: "一件结果：你送去验收的一页或一条横幅。说出你在说可以了之前查了什么。数字留空。",
    },
    {
      en: "Close on this role: a CMS such as WordPress, edits that must not break the page, and acceptance with the design team.",
      zh: "收到这个岗位：WordPress 这样的 CMS、编辑改内容不能把页面弄散、和设计一起做验收。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time the design changed after you had already built the page.",
      zh: "说一次页面已经做出来了，设计又改了。你怎么处理的？",
      answer: {
        en: "Situation: the page was already built, and the design changed.\nYour part: you owned getting the built page back to the new design.\nAction: name what changed, what you kept, and how you checked that it still matched.\nResult: leave a blank for what reached acceptance.",
        zh: "情境：页面已经做出来，设计又改了。\n你负责：让做好的页面回到新设计，是你的事。\n动作：点出改了什么、你保留了什么、你怎么核对它仍然对得上。\n结果：留空，填最后送去验收的是什么。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time acceptance testing found a problem you had to fix before launch.",
      zh: "说一次验收测试查出问题，你在上线前把它修好了。",
      answer: {
        en: "Situation: acceptance found a problem before launch.\nYour part: you owned the fix that had to land before the page went out.\nAction: name the failure they saw, the change you made, and how you showed it was gone.\nResult: leave a blank for the page that passed.",
        zh: "情境：验收在上线前查出一个问题。\n你负责：这个修复必须在页面出去之前落地。\n动作：点出他们看到的失败、你改了什么、你怎么证明它没了。\n结果：留空，填通过验收的那一页。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you and a designer disagreed on what the page should do.",
      zh: "说一次你和设计师对页面该怎么做意见不一致。",
      answer: {
        en: "Situation: you and the designer disagreed on what the page should do.\nYour part: the page had to be buildable and still match the design.\nAction: name the disagreement, the constraint you showed, and what you agreed to ship.\nResult: leave a blank for the page that both of you accepted.",
        zh: "情境：你和设计师对页面该怎么做意见不一致。\n你负责：页面要做得出，也要跟设计对得上。\n动作：点出分歧、你摆出的限制、你们同意上线的做法。\n结果：留空，填你们都接受的那一页。",
      },
    },
    {
      kind: "technical",
      en: "How do you make one page work on a narrow phone and a wide desktop?",
      zh: "同一页怎么同时适应窄屏手机和宽屏桌面？",
      answer: {
        en: "Conclusion: keep one set of content, and change the layout at the widths the design actually uses.\nWhen: the same page must work on a narrow phone and a wide desktop.\nTradeoff: a second page that is easy to tune, against one page that stays correct when the text or the images change.",
        zh: "结论：同一套内容，只在设计真正用到的宽度上改变布局。\n适用：同一页要同时适应窄屏手机和宽屏桌面。\n取舍：另做一页、调起来容易，对上文字或图片一变仍然正确的同一页。",
      },
    },
    {
      kind: "technical",
      en: "What do you check before you call a page ready for acceptance testing?",
      zh: "你觉得一页可以拿去验收之前，会先查什么？",
      answer: {
        en: "Conclusion: check the match to the design, the narrow and wide widths, empty and long text, and the links and images before you hand it over.\nWhen: the design team is about to start acceptance.\nTradeoff: sending it early, against a review spent on problems you could have seen yourself.",
        zh: "结论：交出去之前，核对是否符合设计、窄屏和宽屏、空文本和很长的文本、链接和图片。\n适用：设计团队马上开始验收。\n取舍：早一天送去，对上验收时间花在你自己就能看到的问题上。",
      },
    },
    {
      kind: "technical",
      en: "How do you keep a CMS page from breaking when an editor changes the text or images?",
      zh: "编辑改了文字或图片之后，怎么让 CMS 页面不散掉？",
      answer: {
        en: "Conclusion: lock the layout, and let the editor change text and images only in the places you prepared.\nWhen: a CMS page must survive an edit after you hand it over.\nTradeoff: more freedom for the editor, against a layout that collapses when a headline or a banner is longer than the sample.",
        zh: "结论：把布局固定住，编辑只能在你留好的位置改文字和图片。\n适用：页面交给别人之后，还要经得起一次编辑。\n取舍：给编辑更多自由，对上标题或横幅比样例更长时布局散掉。",
      },
    },
    {
      kind: "technical",
      en: "A page feels slow because of banners and images. What do you change first?",
      zh: "页面因为横幅和图片变慢了。你先改哪一步？",
      answer: {
        en: "Conclusion: change the largest image or banner first: its size, when it loads, and whether it blocks the rest of the page.\nWhen: the page feels slow and the heavy pieces are banners and images.\nTradeoff: compressing everything a little, against fixing the one asset that actually delays the page.",
        zh: "结论：先改最大的那张图或那条横幅，看它的大小、何时加载、会不会挡住页面其余部分。\n适用：页面感觉慢，重的部分是横幅和图片。\n取舍：把所有图都稍微压一点，对上只修真正拖慢页面的那一个资源。",
      },
    },
  ],
};

const backend: CueDeck = {
  id: "backend",
  intro: [
    {
      en: "Name the service you own now, and that callers wait on your API, the database, or the cache. Leave the system name blank.",
      zh: "说出你现在负责的服务，以及调用方在等你的接口、数据库或缓存。系统名留空。",
    },
    {
      en: "One result: a slow API you traced, or a write you made safe to retry. Leave the latency or the error number blank.",
      zh: "一件结果：你追查过的一个变慢的接口，或一次你做成可以安全重试的写入。延迟或错误数字留空。",
    },
    {
      en: "Close on this role: HTTP APIs, PostgreSQL, caching, and asynchronous work.",
      zh: "收到这个岗位：HTTP 接口、PostgreSQL、缓存和异步处理。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time an API got slow and you found the cause.",
      zh: "说一次接口变慢，你是怎么找到原因的。",
      answer: {
        en: "Situation: an API got slow.\nYour part: you owned finding the cause.\nAction: name what you measured first, the step that was actually slow, and the change you made.\nResult: leave a blank for the latency or the error that moved.",
        zh: "情境：一个接口变慢了。\n你负责：找到原因是你的事。\n动作：你先量了什么、真正慢的是哪一步、你改了什么。\n结果：留空，填动了的延迟或错误。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time two callers needed the same API to behave differently.",
      zh: "说一次两个调用方要同一个接口做不一样的事。",
      answer: {
        en: "Situation: two callers needed the same API to behave differently.\nYour part: you owned the contract both of them call.\nAction: name the difference, whether you split the contract or kept one, and what you refused to hide in a special case.\nResult: leave a blank for the behaviour both callers can rely on.",
        zh: "情境：两个调用方要同一个接口做不一样的事。\n你负责：两边都调用的那份约定是你定的。\n动作：点出差异、你是拆开约定还是保持一个、你拒绝藏进特例的是什么。\n结果：留空，填两边都能依赖的那个行为。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time a retry or a timeout made a write happen twice.",
      zh: "说一次重试或超时让一次写入发生了两遍。",
      answer: {
        en: "Situation: a retry or a timeout made one write happen twice.\nYour part: you owned making that write safe to repeat.\nAction: name how you knew it was the same request, and what the second attempt did instead of writing again.\nResult: leave a blank for the duplicate that stopped.",
        zh: "情境：重试或超时让一次写入发生了两遍。\n你负责：让这次写入重复执行也安全。\n动作：点出你怎么知道是同一次请求，以及第二次没有再写，而是做了什么。\n结果：留空，填停掉的那次重复。",
      },
    },
    {
      kind: "technical",
      en: "How do you design an HTTP API so a client can retry it safely?",
      zh: "怎么设计一个客户端可以安全重试的 HTTP 接口？",
      answer: {
        en: "Conclusion: the caller may send the same request again. A repeated write must leave the same result as one write.\nWhen: the network can time out after the server has already done the work.\nTradeoff: telling the caller never to retry, against storing enough to recognise the repeat.",
        zh: "结论：调用方可以再发一次同样的请求。重复的写入必须和只写一次留下同样的结果。\n适用：服务器已经做完，网络仍可能超时。\n取舍：叫调用方不要重试，对上存下足够的信息以认出这一次重复。",
      },
    },
    {
      kind: "technical",
      en: "When do you add a database index, and when do you leave it off?",
      zh: "什么时候加数据库索引，什么时候不加？",
      answer: {
        en: "Conclusion: add an index when a real query is slow because it reads rows it does not need. Leave it off when the write cost is worse than that scan.\nWhen: you have the query and its plan, not only a column that might be filtered.\nTradeoff: a faster read, against slower writes and an index the planner does not use.",
        zh: "结论：真实查询慢，是因为它读了不需要的行，这时加索引。写入代价比这次扫描更差时，不加。\n适用：你手里有这条查询和它的计划，而不只是一个可能会被筛选的列。\n取舍：读更快，对上写更慢，以及优化器根本不用的那条索引。",
      },
    },
    {
      kind: "technical",
      en: "How do caching and asynchronous work change what the caller waits for?",
      zh: "缓存和异步处理会怎样改变调用方要等的东西？",
      answer: {
        en: "Conclusion: a cache changes whether the caller waits for the database. Asynchronous work changes whether the caller waits for the job to finish.\nWhen: you are deciding what the response is allowed to promise.\nTradeoff: a faster response that may be stale or unfinished, against a slower response that is the finished result.",
        zh: "结论：缓存改变的是调用方还要不要等数据库。异步改变的是调用方还要不要等这件事做完。\n适用：你正在决定这次响应可以承诺什么。\n取舍：更快、但可能过期或还没做完的响应，对上更慢、但是做完了的结果。",
      },
    },
    {
      kind: "technical",
      en: "The cache is empty and every request hits the database at once. What do you do?",
      zh: "缓存空了，请求同时打到数据库上。你怎么办？",
      answer: {
        en: "Conclusion: one request rebuilds the empty cache. The others wait, or receive the last value you are still willing to serve.\nWhen: the cache has just expired and traffic is high.\nTradeoff: serving a slightly old value, against letting the database take the full burst.",
        zh: "结论：一个请求去填这个空缓存。其他请求等着，或者拿到你仍愿意返回的上一个值。\n适用：缓存刚失效，流量又高。\n取舍：返回一个稍微旧的值，对上让数据库吃下这一整波。",
      },
    },
  ],
};

const ai: CueDeck = {
  id: "ai",
  intro: [
    {
      en: "Name the assistant or the pipeline you own now. Say that an answer has to come from a source you can show. Leave the product name blank.",
      zh: "说出你现在负责的助手或那条链路，以及答案必须来自你能拿出来的资料。产品名留空。",
    },
    {
      en: "One result: a confident wrong answer you split into retrieval or generation, or a pipeline you evaluated. Leave the accuracy number blank.",
      zh: "一件结果：一个答得很肯定但错了的答案，你把它分成检索问题或生成问题；或者一条你评估过的链路。正确率数字留空。",
    },
    {
      en: "Close on this role: retrieval from documents, keyword search together with vector search, and a check that the answer stays faithful to the source.",
      zh: "收到这个岗位：从文档检索、关键词和向量一起用，以及答案是否忠实于资料。",
    },
  ],
  prompts: [
    {
      kind: "behavioural",
      en: "Tell me about a time an assistant answered confidently and was wrong.",
      zh: "说一次助手答得很肯定，但答案是错的。",
      answer: {
        en: "Situation: the assistant answered with confidence and was wrong.\nYour part: you owned finding whether the source or the wording was at fault.\nAction: name the question, what was retrieved, and whether the answer followed that source.\nResult: leave a blank for the check that now catches this kind of mistake.",
        zh: "情境：助手答得很肯定，但答案是错的。\n你负责：分清是资料的问题还是措辞的问题。\n动作：点出那道问题、检索到了什么、答案有没有跟着那份资料。\n结果：留空，填现在能抓住这一类错误的检查。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time people wanted the model to know documents it had never seen.",
      zh: "说一次别人希望模型知道它没见过的文档。",
      answer: {
        en: "Situation: people wanted the model to answer from documents it had not been trained on.\nYour part: you chose how those documents would reach an answer.\nAction: say whether you retrieved them, and what you refused to solve by hoping the model remembered.\nResult: leave a blank for an answer you could point back to a passage.",
        zh: "情境：别人希望模型回答它没训练过的文档。\n你负责：这些文档怎样进入答案，是你选的。\n动作：说明你是不是去检索它们，以及你拒绝靠模型应该记得来解决的是什么。\n结果：留空，填一个你能指回某段资料的答案。",
      },
    },
    {
      kind: "behavioural",
      en: "Tell me about a time you had to show that an answer came from a source, not from the model guessing.",
      zh: "说一次你必须证明答案来自资料，而不是模型在猜。",
      answer: {
        en: "Situation: you had to show that an answer came from a source.\nYour part: you owned the evidence, not only the sentence.\nAction: name the passage you showed, and what you did when the answer added something the passage did not say.\nResult: leave a blank for a question a reviewer could check from the source alone.",
        zh: "情境：你必须证明答案来自资料。\n你负责：你交出的是证据，不只是那句话。\n动作：点出你出示的那段，以及答案多写了资料里没有的内容时你做了什么。\n结果：留空，填审查者只看资料就能核对的那道问题。",
      },
    },
    {
      kind: "technical",
      en: "Walk through a retrieval pipeline from documents to an answer.",
      zh: "从文档到答案，把检索这条链路走一遍。",
      answer: {
        en: "Conclusion: walk it in order: documents, chunks, the index, the query, the passages you keep, then an answer that may use only those passages.\nWhen: someone asks how an answer is produced.\nTradeoff: a shorter story that starts at the model, against a path where a wrong answer can be traced to one step.",
        zh: "结论：按顺序走：文档、切块、索引、查询、留下的段落，然后是只使用这些段落的答案。\n适用：有人问答案是怎么来的。\n取舍：从模型讲起的短版本，对上一条错了也能追到某一步的路径。",
      },
    },
    {
      kind: "technical",
      en: "When do you retrieve from documents, and when do you fine-tune instead?",
      zh: "什么时候从文档里检索，什么时候改去微调？",
      answer: {
        en: "Conclusion: retrieve when the facts live in documents that change. Fine-tune when you need the model to change how it answers, and the facts are not what changes.\nWhen: the model is wrong about content it was never given, or wrong about the form of the answer.\nTradeoff: an index you can update the same day, against a training run that goes stale on facts.",
        zh: "结论：事实在会变的文档里，就检索。要改的是回答方式，而且变的不是事实，才微调。\n适用：模型错在从没给过它的内容上，或者错在答案的形式上。\n取舍：当天就能更新的索引，对上一次把事实训进去、很快就过时的训练。",
      },
    },
    {
      kind: "technical",
      en: "Why combine keyword search with vector search, and where does a reranker sit?",
      zh: "为什么关键词检索要和向量检索一起用？重排放在哪一步？",
      answer: {
        en: "Conclusion: keyword search keeps the exact terms. Vector search keeps a similar meaning. A reranker reads that short list and orders it again before the model answers.\nWhen: one method finds the document and the other misses it, or the top hits are only roughly related.\nTradeoff: the cost of a second pass, against an answer written from a passage that was never the best one.",
        zh: "结论：关键词检索保住原词。向量检索保住相近的意思。重排读那份短名单，在模型作答前再排一次。\n适用：一种方法能找回文档、另一种会漏，或者排在前面的只是大概相关。\n取舍：多一次计算的成本，对上答案写自一段本来就不是最好的资料。",
      },
    },
    {
      kind: "technical",
      en: "The right passage was retrieved, but the answer is still wrong. How do you separate retrieval from generation?",
      zh: "正确段落已经检索到了，答案还是错的。怎么把检索问题和生成问题分开？",
      answer: {
        en: "Conclusion: if the right passage is in the context and the answer still contradicts it, the failure is generation. If the right passage never arrived, the failure is retrieval.\nWhen: you are looking at one wrong answer.\nTradeoff: changing the prompt while the index is the actual gap, against rebuilding the index while the model is ignoring a good passage.",
        zh: "结论：正确段落已经在上下文里，答案仍和它矛盾，这是生成的问题。正确段落根本没到，这是检索的问题。\n适用：你在查一个错答案。\n取舍：索引才是缺口时去改提示词，对上模型明明有好段落却不用时去重建索引。",
      },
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

export function groupPrompts(prompts: readonly CuePrompt[]): Record<CueKind, CuePrompt[]> {
  const grouped: Record<CueKind, CuePrompt[]> = { behavioural: [], technical: [] };
  for (const item of prompts) grouped[item.kind].push(item);
  return grouped;
}
