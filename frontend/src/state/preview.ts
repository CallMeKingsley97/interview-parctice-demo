import type { Report } from "../api/types";
import { DEFAULT_ROLE } from "../features/setup/defaultRole";
import type { AppState } from "./session";

export type PreviewPage = "setup" | "check" | "speaking" | "listening" | "thinking" | "video" | "review" | "empty" | "fail";

const report: Report = {
  headline: "A promising start, with opportunities to strengthen your interview performance.",
  headlineZh: "开局不错，面试表现还有可以加强的地方。",
  summary: "You have a good foundation. More specific examples will show how you handle the work of this role.",
  summaryZh: "基础是有的。再补上更具体的例子，才能看出你怎么做这个岗位的事。",
  overallScore: 5.8,
  maxScore: 10,
  dimensions: [
    { key: "answer_relevance", label: "Answer relevance", score: 5, reason: "The answer stayed near the question, then drifted into the project goal.", reasonZh: "回答先贴着问题，后来滑到了项目目标上。" },
    { key: "answer_structure", label: "Answer structure", score: 4, reason: "The sequence of what happened was hard to follow.", reasonZh: "事情发生的顺序不好跟上。" },
    { key: "specific_examples", label: "Specific examples", score: 2, reason: "The answer named an aim and not a concrete decision.", reasonZh: "回答只说了目标，没有说出一个具体决定。" },
  ],
  moves: [
    { text: "Name the problem and your own part in it before you describe the team.", textZh: "先说问题和你自己的部分，再讲团队。" },
    { text: "Add one concrete decision and what changed because of it.", textZh: "补上一个具体决定，以及它带来的变化。" },
  ],
  reframes: [{
    problem: "The project’s problem stays vague, with no detail about what was going wrong.",
    problemZh: "项目问题一直很含糊，没有说清楚当时哪里出了问题。",
    whatYouSaid: "The objective of the project was to get users to learn a job.",
    sayItLikeThis: "The project aimed to address the lack of user confidence in AI-generated job recommendations, which resulted in low engagement and trust.",
    sayItLikeThisZh: "这个项目要解决的是：用户不相信 AI 给出的职位推荐，所以参与度和信任都很低。",
  }],
  workedWell: {
    summary: "You showed how visible explanations can help someone trust a recommendation.",
    summaryZh: "你说明了把解释展示出来，能帮助别人信任一条推荐。",
    quote: "I would provide explanations to help users understand why the AI is recommending something to them.",
  },
  sectionRollup: "Your answers described the aim of the work. They rarely named the decision you made or what changed afterward.",
  sectionRollupZh: "你的回答都在讲工作目标，很少说出你做了哪个决定，以及之后发生了什么变化。",
  cameraSummary: "At five minutes you looked at the screen and kept a steady posture.",
  cameraSummaryZh: "五分钟时你看着屏幕，姿势保持稳定。",
};

function previewForm(form: AppState["form"]): AppState["form"] {
  const title = form.jobTitle.trim();
  const isDefault = !title || title === DEFAULT_ROLE.jobTitle;
  if (!isDefault) return form;
  return {
    ...form,
    jobTitle: title || DEFAULT_ROLE.jobTitle,
    company: form.company.trim() || DEFAULT_ROLE.company,
    jdText: form.jdText.trim() || DEFAULT_ROLE.jdText,
    resumeText: form.resumeText.trim() || DEFAULT_ROLE.resumeText,
  };
}

export function previewPageFrom(screen: string, reportStatus: string, aiState: string, serverCamera = false): PreviewPage {
  if (screen === "check") return "check";
  if (screen === "interview") {
    if (serverCamera) return "video";
    return aiState === "LISTENING" ? "listening" : aiState === "THINKING" ? "thinking" : "speaking";
  }
  if (screen === "review") return reportStatus === "EMPTY" ? "empty" : reportStatus === "FAILED" ? "fail" : "review";
  return "setup";
}

export function withPreview(current: AppState, page: PreviewPage): AppState {
  const interview = page === "speaking" || page === "listening" || page === "thinking" || page === "video";
  const review = page === "review" || page === "empty" || page === "fail";
  const form = previewForm(current.form);
  return {
    ...current,
    form,
    screen: interview ? "interview" : review ? "review" : page,
    banner: "",
    toast: "",
    sessionId: null,
    serverCamera: page === "video",
    ending: false,
    submitting: false,
    starting: false,
    planStatus: page === "setup" ? "" : "READY",
    deviceId: page === "check" ? "preview-mic" : current.deviceId,
    mics: page === "check" ? [{ id: "preview-mic", label: "Built-in microphone" }] : current.mics,
    micsLoaded: page === "check" ? true : current.micsLoaded,
    micNamed: page === "check" ? true : current.micNamed,
    micPassedDeviceId: page === "check" ? "preview-mic" : current.micPassedDeviceId,
    micMessage: page === "check" ? "k:micReady" : current.micMessage,
    voiceLive: interview,
    pageLink: interview ? "up" : current.pageLink,
    speechLink: "up",
    captionLatencyMs: interview ? 900 : null,
    previousCaptionLatencyMs: interview ? 2700 : null,
    replyLatencyMs: page === "speaking" || page === "video" ? 7400 : null,
    micLevel: page === "listening" ? 0.86 : page === "speaking" ? 0.64 : page === "video" ? 0.5 : page === "thinking" ? 0 : page === "check" ? current.micLevel : 0,
    startedAt: interview ? Date.now() : current.startedAt,
    durationMs: interview ? 15 * 60 * 1000 : current.durationMs,
    slotNo: interview ? 2 : current.slotNo,
    totalSlots: interview ? 4 : current.totalSlots,
    questionType: interview ? "BEHAVIOURAL" : current.questionType,
    turnKind: interview ? "QUESTION" : current.turnKind,
    aiState: page === "thinking" ? "THINKING" : page === "listening" ? "LISTENING" : interview ? "SPEAKING" : current.aiState,
    aiText: interview ? "Tell me about a time you had to manage conflicting stakeholder expectations during a project." : current.aiText,
    userText: interview ? "I coordinated with stakeholders and proposed a phased rollout, prioritising outlets that were ready. This allowed us to launch smoothly with minimal disruption and improved team coordination while meeting business goals." : current.userText,
    lines: interview ? [
      { id: "preview-ai-1", role: "ai", text: "Walk me through how you would approach the first 90 days in this role.", referenceZh: "讲一下你入职前 90 天会怎么做。", final: true, turnId: "preview-1" },
      { id: "preview-user-1", role: "user", text: "I would learn the current journey, then sit with the team that owns the busiest step.", referenceZh: null, final: true, turnId: "preview-1" },
      { id: "preview-ai-2", role: "ai", text: "Tell me about a time you had to manage conflicting stakeholder expectations during a project.", referenceZh: "说一次项目里各方期待互相冲突，你是怎么处理的。", final: true, turnId: "preview-2" },
      { id: "preview-user-2", role: "user", text: "I coordinated with stakeholders and proposed a phased rollout, prioritising outlets that were ready. This allowed us to launch smoothly with minimal disruption and improved team coordination while meeting business goals.", referenceZh: null, final: true, turnId: "preview-2" },
    ] : current.lines,
    speechMode: form.speechMode,
    reportStatus: page === "empty" ? "EMPTY" : page === "fail" ? "FAILED" : page === "review" ? "READY" : "",
    reportError: page === "fail" ? "k:reportFail" : "",
    report: page === "review" ? report : null,
  };
}
