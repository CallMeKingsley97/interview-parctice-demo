export type QuestionType = "INTRODUCTORY" | "BEHAVIOURAL" | "TECHNICAL";
export type SpeechMode = "B1" | "B2";
export type ModelProfile = "local" | "remote";

export type ProfileAvailability = {
  local: boolean;
  remote: boolean;
};

export type SpeechOptions = {
  defaultMode: SpeechMode;
  b1Available: boolean;
  textModel: ProfileAvailability;
  b2Profile: ProfileAvailability;
};
export type PlanStatus = "GENERATING" | "READY" | "FAILED" | "INVALID_JOB";
export type SessionStatus = "CREATED" | "IN_PROGRESS" | "ENDING" | "COMPLETED" | "ABORTED" | "FAILED";
export type ReportStatus = "NONE" | "GENERATING" | "READY" | "EMPTY" | "FAILED";
export type AiState = "LISTENING" | "THINKING" | "SPEAKING" | "ENDING";
export type TurnKind = "OPENING" | "QUESTION" | "FOLLOW_UP" | "CLARIFICATION" | "CLOSING";

export type ApiErrorBody = {
  requestId?: string;
  error?: {
    code?: string;
    message?: string;
    retryable?: boolean;
    details?: Record<string, unknown>;
  };
};

export class ApiError extends Error {
  code: string;
  status: number;

  constructor(message: string, code = "", status = 0) {
    super(message);
    this.code = code;
    this.status = status;
  }
}

export type ParseResult = {
  parseStatus: "SUCCESS" | "FAILED";
  text: string;
  charCount?: number;
  truncated?: boolean;
  mimeType?: string;
  message?: string | null;
};

export type CreateSessionResponse = {
  sessionId: string;
  sessionStatus: SessionStatus;
  planStatus: PlanStatus;
  speechMode: SpeechMode;
  speechModeReason: string;
  connections: { eventsUrl: string; audioUrl: string };
  tickets: { eventsTicket: string; audioTicket: string; expiresAt: string };
};

export type SessionResponse = {
  sessionId: string;
  sessionStatus: SessionStatus;
  planStatus: PlanStatus;
  reportStatus: ReportStatus;
  speechMode: SpeechMode;
  speechModeReason: string;
  questionCount: number;
  planMessage?: string | null;
};

export type StartResponse = {
  sessionId: string;
  sessionStatus: SessionStatus;
  startedAt: string;
  durationMs: number;
  cameraEnabled: boolean;
  questionCount: number;
};

export type Dimension = {
  key: string;
  label?: string;
  score?: number;
  reason?: string;
  reasonZh?: string | null;
};

export type Report = {
  headline?: string;
  headlineZh?: string | null;
  summary?: string;
  summaryZh?: string | null;
  overallScore?: number;
  maxScore?: number;
  dimensions?: Dimension[];
  moves?: { text?: string; textZh?: string | null; dimensionKey?: string }[];
  reframes?: {
    problem?: string;
    problemZh?: string | null;
    whatYouSaid?: string;
    sayItLikeThis?: string;
    sayItLikeThisZh?: string | null;
  }[];
  workedWell?: { summary?: string; summaryZh?: string | null; quote?: string; quoteSourceSeq?: number } | null;
  sectionRollup?: string;
  sectionRollupZh?: string | null;
  cameraSummary?: string;
  cameraSummaryZh?: string | null;
  speechMode?: SpeechMode;
  speechModeReason?: string;
};

export type ReportResponse = {
  sessionId?: string;
  reportStatus: ReportStatus;
  report?: Report | null;
  message?: string;
  error?: { message?: string };
};

export type ServerEvent = {
  type: string;
  serverSeq?: number;
  turnId?: string;
  payload?: Record<string, unknown>;
};
