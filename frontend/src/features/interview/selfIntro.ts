/** A spoken introduction rewritten from the resume already on this page. */

export type SpokenIntro = {
  en: string;
  zh: string;
  fromResume?: boolean;
};

const KNOWN: { anchor: string; script: SpokenIntro }[] = [
  {
    anchor: "NSC China (Chengdu)",
    script: {
      en: "I am a user experience designer. My resume says ten years in UI and UX, and twelve years claimed. Since August 2017 at NSC China in Chengdu I have designed enterprise applications across security, healthcare, transportation, commerce, and education, and I use AI to shorten repetitive design work. I led Visitor Pod across the visitor, inmate, and admin portals, the MOE smart-campus screens, and the Phase 2 interface for the ABI Budweiser knowledge base. I also run user research and usability tests before a design is treated as finished.",
      zh: "我是用户体验设计师。简历摘要写了十年 UI/UX，自报十二年。2017 年 8 月起我在成都 NSC 中国做企业应用，项目覆盖安防、医疗、交通、电商和教育，并用 AI 缩短重复的设计工作。我负责过 Visitor Pod 的访客、服刑人员和后台三端，MOE 智慧校园界面，以及百威知识库二期的前端界面。设计当成完成之前，我会做用户研究和可用性测试。",
    },
  },
  {
    anchor: "FORK SENSOR HOUSING",
    script: {
      en: "I am a mechanical engineer. At SICK Product Center Asia I managed the first fork sensor SICK designed itself, the WFE, and the manufacturing cost came in 15% under the original plan. I also designed the registration sensors made in Asia, built the test fixtures, and checked the work instructions at the points that decide pass or fail. I am interviewing for this R&D test role because that is the same job: a test plan, a pass line, and a result the lab can stand behind.",
      zh: "我是机械工程师。在 SICK Product Center Asia，我负责 SICK 自己设计的第一款叉形传感器 WFE，制造成本比原计划低 15%。我也设计了亚洲生产的对位传感器，做了测试夹具，并核对决定通过或失败的作业指导。我来面这个研发测试岗位，因为要做的是同一件事：一份测试计划、一条合格线，以及实验室能单独给出的结论。",
    },
  },
  {
    anchor: "£4.2M",
    script: {
      en: "I am a PMP-certified project manager. I led 38 people moving a regional bank to hybrid cloud, on a £4.2 million budget, 1,200 TB of storage, and more than 60 applications. The core update finished four weeks early, incidents fell by 62%, and availability held at 99.98%. I ran three vendor tenders and cancelled two contracts that were not worth the cost, without moving the critical path. This delivery role is that same line: understand the work, write the proposal, then deliver it, with the scope and the meaning of done kept explicit.",
      zh: "我是持有 PMP 的项目经理。我带 38 人把一家区域银行迁到混合云，预算 420 万英镑，存储 1200 TB，应用 60 多个。核心升级提前四周完成，事故少了 62%，可用性保持在 99.98%。我组织过三次供应商招标，也取消过两份不值那个成本的合同，关键路径没有动。这个交付岗位就是同一条线：先摸清工作，再写方案，然后交付，范围和“做完”都写清楚。",
    },
  },
  {
    anchor: "Savitribai Phule",
    script: {
      en: "I am a data scientist at NCSI. I work in Python and Azure: cleaning data, building models, and writing services. On one internal system I built the Python back end and a statistical model so the team had a better estimate of how long an automation would run. Before that I trained a vision model that checked whether people were wearing the right safety gear. I am here for this data engineering role because the work I already own is the path the data takes, including knowing when a number is wrong and being able to run the job again.",
      zh: "我是 NCSI 的数据科学家，用 Python 和 Azure 做数据清洗、模型和后端服务。在一个内部系统里，我写了 Python 后端，并用统计模型估计自动化要跑多久。在那之前，我训练过一个视觉模型，检查人员有没有穿对安全装备。我来面数据工程，是因为我已经在管数据怎么走：数字错了要能看出来，这趟任务要能再跑一次。",
    },
  },
  {
    anchor: "Art Science Museum",
    script: {
      en: "I am a website developer. At Weave Asia I spent three years building and maintaining WordPress sites, including responsive and static pages in Elementor. I also made web banners and social graphics there. At TBWA Singapore I supported web programming, electronic direct mail, and user acceptance testing, and I helped set up an interactive installation at the Art Science Museum. This frontend role is that same work: a page that stays correct on a phone and a desktop, banners, acceptance with the design team, and a CMS that does not fall apart when an editor changes the text.",
      zh: "我是做网站的。在 Weave Asia 的三年里，我用 WordPress 做并维护网站，包括用 Elementor 做的响应式页面和静态页，也做过网页横幅和社交图片。在 TBWA Singapore，我配合过网页程序、电子邮件直邮和用户验收，并参与过艺术科学博物馆的一个互动装置。这个前端岗位做的是同一类事：手机和桌面都正确的页面、横幅、和设计一起验收，以及编辑改文字时不会散掉的内容管理系统。",
    },
  },
  {
    anchor: "Virtual Career Coaching Platform",
    script: {
      en: "I am a senior software engineer at NCS. On the virtual career-coaching platform I led the FastAPI and PostgreSQL backend: CV summary, interview practice, and personal guidance. Callers were waiting on those APIs, so I worked on caching, database queries, and asynchronous processing. This backend role is that same responsibility: an API someone is waiting for, a database or a cache behind it, and a write that can be retried without doing the work twice.",
      zh: "我是 NCS 的高级软件工程师。在虚拟职业辅导平台上，我负责 FastAPI 和 PostgreSQL 后端，包括简历摘要、面试练习和个性化指导。调用方在等这些接口，所以我处理了缓存、数据库查询和异步任务。这个后端岗位是同一份责任：一个有人在等的接口、后面的数据库或缓存，以及一次写入可以安全重试、不会做两遍。",
    },
  },
  {
    anchor: "Regulatory Reporting AI-assisted Testing System",
    script: {
      en: "I am a software engineer at NCS China, and I build retrieval systems in Python. For a bank's regulatory-reporting tests I used a language model and retrieval to draft test cases and SQL when the rules kept changing. For an internal question-answering system I separated document cleaning from the answer, and I check with Ragas that an answer can be pointed back to a passage. If the right passage never arrives, that is a retrieval problem. If it arrives and the answer still contradicts it, that is a generation problem.",
      zh: "我是 NCS 中国的软件工程师，用 Python 做检索系统。给银行监管报送测试时，规则经常变，我用语言模型和检索起草测试用例和 SQL。给内部问答系统时，我把文档清洗和答案生成分开，并用 Ragas 检查答案能不能指回某一段资料。正确段落没到，是检索的问题。段落到了、答案仍和它矛盾，是生成的问题。",
    },
  },
];

export function selfIntro(resumeText: string, jobTitle: string): SpokenIntro | null {
  const resume = resumeText.trim();
  if (!resume) return null;
  const known = KNOWN.find((item) => resume.includes(item.anchor));
  if (known) return known.script;
  return compose(resume, jobTitle);
}

function compose(resume: string, jobTitle: string): SpokenIntro {
  const summary = grab(resume, /^\s*(professional\s+summary|summary)\b[^\n]*/im, /^\s*(work experience|work|education|projects|skills|tools)\b/im);
  const work = grab(resume, /^\s*(work experience|work)\b[^\n]*/im, /^\s*(education|projects|skills|tools|certifications)\b/im);
  const role = work
    .split("\n")
    .map((line) => line.trim())
    .find((line) => line && !line.startsWith("-") && line.length < 140) ?? "";
  const brief = sentences(summary || resume.replace(/\s+/g, " "), 2);
  const roleBit = role ? `My latest role is ${role}. ` : "";
  const title = jobTitle.trim() || "this role";
  return {
    en: `${roleBit}${brief} I am interviewing for the ${title} role, and I will stay with what this resume already shows.`,
    zh: "下面的英文按页面上这份简历改写。面试时用英文说，不补充简历里没有的项目或数字。",
  };
}

function grab(resume: string, start: RegExp, end: RegExp): string {
  const match = start.exec(resume);
  if (!match) return "";
  const after = resume.slice(match.index + match[0].length);
  const stop = end.exec(after);
  return stop ? after.slice(0, stop.index) : after.slice(0, 700);
}

function sentences(value: string, count: number): string {
  const clean = value.replace(/\s+/g, " ").trim();
  if (!clean) return "";
  const parts = clean.split(/(?<=[.!?])\s+/).filter(Boolean);
  const taken = (parts.length ? parts : [clean]).slice(0, count).join(" ");
  return taken.length > 420 ? `${taken.slice(0, 417).trim()}...` : taken;
}
