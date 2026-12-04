import { api } from "./client";
import type {
  CreateSessionResponse,
  ParseResult,
  QuestionType,
  ReportResponse,
  SessionResponse,
  SpeechMode,
  StartResponse,
} from "./types";

export function parseDocument(file: File) {
  const body = new FormData();
  body.append("file", file);
  return api<ParseResult>("/api/v1/interview/documents/parse", { method: "POST", body });
}

export function createSession(input: {
  jobTitle: string;
  company: string;
  jdText: string;
  resumeText: string;
  questionTypes: QuestionType[];
  speechMode: SpeechMode;
  cameraEnabled: boolean;
}) {
  return api<CreateSessionResponse>("/api/v1/interview/sessions", {
    method: "POST",
    body: { ...input, language: "en-US" },
  });
}

export function getSession(sessionId: string) {
  return api<SessionResponse>(`/api/v1/interview/sessions/${sessionId}`);
}

export function retryPlan(sessionId: string) {
  return api<{ sessionId: string; planStatus: string }>(`/api/v1/interview/sessions/${sessionId}/plan/retry`, {
    method: "POST",
  });
}

export function startSession(sessionId: string) {
  return api<StartResponse>(`/api/v1/interview/sessions/${sessionId}/start`, { method: "POST" });
}

export function endSession(sessionId: string) {
  return api<{ sessionId: string; sessionStatus: string; reportStatus: string }>(
    `/api/v1/interview/sessions/${sessionId}/end`,
    { method: "POST" },
  );
}

export function getReport(sessionId: string) {
  return api<ReportResponse>(`/api/v1/interview/sessions/${sessionId}/report`);
}

export function uploadSnapshot(sessionId: string, minuteMark: number, file: Blob) {
  const body = new FormData();
  body.append("file", file, `minute-${minuteMark}.jpg`);
  body.append("minuteMark", String(minuteMark));
  return api(`/api/v1/interview/sessions/${sessionId}/snapshots`, { method: "POST", body });
}
