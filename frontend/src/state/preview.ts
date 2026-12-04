import type { Report } from "../api/types";
import type { AppState } from "./session";

export type PreviewPage = "setup" | "check" | "speaking" | "listening" | "thinking" | "video" | "review" | "empty" | "fail";

const report: Report = {
  headline: "A promising start, with opportunities to strengthen your interview performance.",
  summary: "You have a good foundation. More specific examples will show how you handle the work of this role.",
  overallScore: 5.8,
  maxScore: 10,
  dimensions: [
    { key: "answer_relevance", label: "Answer relevance", score: 5, reason: "The answer stayed near the question, then drifted into the project goal." },
    { key: "answer_structure", label: "Answer structure", score: 4, reason: "The sequence of what happened was hard to follow." },
    { key: "specific_examples", label: "Specific examples", score: 2, reason: "The answer named an aim and not a concrete decision." },
  ],
  moves: [
    { text: "Name the problem and your own part in it before you describe the team." },
    { text: "Add one concrete decision and what changed because of it." },
  ],
  reframes: [{
    problem: "The project’s problem stays vague, with no detail about what was going wrong.",
    whatYouSaid: "The objective of the project was to get users to learn a job.",
    sayItLikeThis: "The project aimed to address the lack of user confidence in AI-generated job recommendations, which resulted in low engagement and trust.",
  }],
  workedWell: {
    summary: "You showed how visible explanations can help someone trust a recommendation.",
    quote: "I would provide explanations to help users understand why the AI is recommending something to them.",
  },
  sectionRollup: "Your answers described the aim of the work. They rarely named the decision you made or what changed afterward.",
  cameraSummary: "At five minutes you looked at the screen and kept a steady posture.",
};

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
  const form = current.form.jobTitle.trim()
    ? current.form
    : { ...current.form, jobTitle: "Senior UX Designer", company: current.form.company || "DBS" };
  return {
    ...current,
    form,
    screen: interview ? "interview" : review ? "review" : page,
    banner: "",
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
