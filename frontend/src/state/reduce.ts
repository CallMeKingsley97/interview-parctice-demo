import type { AiState, PlanStatus, QuestionType, ReportStatus, ServerEvent, SpeechMode, TurnKind } from "../api/types";

export type ScreenName = "setup" | "check" | "interview" | "review";

export type TranscriptLine = {
  id: string;
  role: "ai" | "user";
  text: string;
  referenceZh: string | null;
  final: boolean;
  turnId: string | null;
};

export type LiveState = {
  screen: ScreenName;
  banner: string;
  planStatus: PlanStatus | "";
  planMessage: string;
  speechMode: SpeechMode;
  speechModeReason: string;
  lastServerSeq: number;
  aiState: AiState | "";
  aiTurnId: string | null;
  turnId: string | null;
  turnKind: TurnKind | "";
  aiText: string;
  userText: string;
  lines: TranscriptLine[];
  slotNo: number;
  totalSlots: number;
  questionType: QuestionType | "";
  followUpCount: number;
  reportStatus: ReportStatus | "";
  ending: boolean;
};

export const initialLive = (): LiveState => ({
  screen: "setup",
  banner: "",
  planStatus: "",
  planMessage: "",
  speechMode: "B1",
  speechModeReason: "requested",
  lastServerSeq: 0,
  aiState: "",
  aiTurnId: null,
  turnId: null,
  turnKind: "",
  aiText: "",
  userText: "",
  lines: [],
  slotNo: 0,
  totalSlots: 0,
  questionType: "",
  followUpCount: 0,
  reportStatus: "",
  ending: false,
});

function payload(event: ServerEvent): Record<string, unknown> {
  return event.payload ?? {};
}

function asString(value: unknown): string {
  return typeof value === "string" ? value : "";
}

function applySlot(state: LiveState, body: Record<string, unknown>): LiveState {
  const slotNo = typeof body.slotNo === "number" ? body.slotNo : state.slotNo;
  const totalSlots = typeof body.totalSlots === "number" ? body.totalSlots : state.totalSlots;
  if (slotNo === state.slotNo && totalSlots === state.totalSlots) return state;
  return { ...state, slotNo, totalSlots };
}

function gloss(value: unknown): string | null {
  const text = typeof value === "string" ? value.trim() : "";
  return text ? text : null;
}

function appendAi(state: LiveState, text: string, turnId: string | null, kind: TurnKind | "", referenceZh: string | null): LiveState {
  if (!text) return { ...state, turnKind: kind || state.turnKind };
  const sameTurn = turnId ? state.lines.findIndex((line) => line.role === "ai" && line.turnId === turnId) : -1;
  if (sameTurn >= 0) {
    const lines = state.lines.map((line, index) => {
      if (index !== sameTurn) return line;
      return { ...line, text, referenceZh: referenceZh ?? line.referenceZh };
    });
    return { ...state, aiText: text, turnKind: kind || state.turnKind, lines };
  }
  const last = state.lines[state.lines.length - 1];
  if (last?.role === "ai" && last.text === text) {
    if (!referenceZh || referenceZh === last.referenceZh) {
      return { ...state, aiText: text, turnKind: kind || state.turnKind };
    }
    const lines = state.lines.slice(0, -1).concat({ ...last, referenceZh });
    return { ...state, aiText: text, turnKind: kind || state.turnKind, lines };
  }
  return {
    ...state,
    aiText: text,
    turnKind: kind || state.turnKind,
    lines: [...state.lines, { id: `ai-${state.lines.length}`, role: "ai", text, referenceZh, final: true, turnId }],
  };
}

function appendUser(state: LiveState, text: string, final: boolean, turnId: string | null): LiveState {
  const last = state.lines[state.lines.length - 1];
  const sameOpen = last?.role === "user" && !last.final && (!turnId || !last.turnId || last.turnId === turnId);
  if (sameOpen) {
    const lines = state.lines.slice(0, -1).concat({ ...last, text, final, turnId: turnId || last.turnId, referenceZh: null });
    return { ...state, userText: text, lines };
  }
  if (!text) return state;
  return {
    ...state,
    userText: text,
    lines: [...state.lines, { id: `user-${state.lines.length}`, role: "user", text, referenceZh: null, final, turnId }],
  };
}

export function reduceEvent(state: LiveState, event: ServerEvent): LiveState {
  if (typeof event.serverSeq === "number") {
    if (event.serverSeq <= state.lastServerSeq) return state;
    state = { ...state, lastServerSeq: event.serverSeq };
  }
  const body = payload(event);
  switch (event.type) {
    case "SPEECH_MODE":
      return {
        ...state,
        speechMode: body.mode === "B2" ? "B2" : body.mode === "B1" ? "B1" : state.speechMode,
        speechModeReason: asString(body.reason) || state.speechModeReason,
      };
    case "PLAN_STATUS":
      return {
        ...state,
        planStatus: (asString(body.status) || state.planStatus) as LiveState["planStatus"],
        planMessage: asString(body.message) || state.planMessage,
      };
    case "AI_STATE": {
      const aiState = asString(body.state) as AiState;
      const turnId = event.turnId || asString(body.turnId) || state.turnId;
      return {
        ...state,
        aiState,
        turnId,
        ending: state.ending || aiState === "ENDING",
      };
    }
    case "AI_TEXT": {
      const turn = event.turnId || asString(body.turnId) || null;
      const kind = (asString(body.kind) || state.turnKind) as TurnKind | "";
      const next = appendAi(state, asString(body.text), turn, kind, gloss(body.referenceZh));
      const spoken = turn && turn !== state.aiTurnId ? { ...next, aiTurnId: turn, turnId: turn } : next;
      return applySlot(spoken, body);
    }
    case "QUESTION": {
      const kind = (asString(body.kind) || state.turnKind) as TurnKind | "";
      const next = appendAi(state, asString(body.text), event.turnId || null, kind, gloss(body.referenceZh));
      return {
        ...next,
        slotNo: typeof body.slotNo === "number" ? body.slotNo : state.slotNo,
        totalSlots: typeof body.totalSlots === "number" ? body.totalSlots : state.totalSlots,
        questionType: (asString(body.questionType) || state.questionType) as QuestionType | "",
        followUpCount: typeof body.followUpCount === "number" ? body.followUpCount : 0,
      };
    }
    case "USER_TRANSCRIPT":
      return appendUser(state, asString(body.text), body.final !== false, event.turnId || null);
    case "REPORT_STATUS":
      return { ...state, reportStatus: (asString(body.status) || state.reportStatus) as ReportStatus | "" };
    case "ERROR":
      return { ...state, banner: asString(body.message) || "k:somethingWrong" };
    default:
      return state;
  }
}

export function phaseCopy(state: Pick<LiveState, "turnKind" | "aiState" | "slotNo" | "totalSlots" | "questionType" | "followUpCount">) {
  const slotNo = state.slotNo || 0;
  const totalSlots = state.totalSlots || 0;
  const questionType = state.questionType || "";
  if (state.turnKind === "OPENING") return { kind: "opening" as const, slotNo, totalSlots, questionType };
  if (state.turnKind === "CLOSING" || state.aiState === "ENDING") return { kind: "closing" as const, slotNo, totalSlots, questionType };
  if (state.turnKind === "CLARIFICATION") return { kind: "clarification" as const, slotNo, totalSlots, questionType };
  if (state.turnKind === "FOLLOW_UP" || state.followUpCount > 0) return { kind: "followUp" as const, slotNo, totalSlots, questionType };
  return { kind: "question" as const, slotNo, totalSlots, questionType };
}
