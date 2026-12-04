import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { withTicket } from "../api/client";
import { createSession, endSession, getReport, getSession, parseDocument, retryPlan, startSession } from "../api/endpoints";
import { ApiError, type QuestionType, type Report, type ServerEvent, type SpeechMode } from "../api/types";
import { startCapture } from "../audio/capture";
import { heardLevel } from "../audio/level";
import { labelsHidden, listMicrophones, micErrorText, preferredMicrophoneId, runMicCheck, unlockMicrophones } from "../audio/micCheck";
import { PlayerQueue } from "../audio/player";
import { SAMPLE_CASES } from "../features/setup/presets";
import { withPreview, type PreviewPage } from "./preview";
import { initialLive, reduceEvent, type LiveState } from "./reduce";

export type FormState = {
  jobTitle: string;
  company: string;
  jdText: string;
  resumeText: string;
  speechMode: SpeechMode;
  cameraOn: boolean;
  consent: boolean;
};

export type AppState = LiveState & {
  form: FormState;
  presetId: string;
  typeOrder: QuestionType[];
  jdFileName: string;
  resumeFileName: string;
  errors: Record<string, string>;
  sessionId: string | null;
  eventsUrl: string;
  audioUrl: string;
  eventsTicket: string;
  audioTicket: string;
  deviceId: string;
  mics: { id: string; label: string }[];
  micsLoaded: boolean;
  micNamed: boolean;
  micPassedDeviceId: string | null;
  micMessage: string;
  micLevel: number;
  voiceLive: boolean;
  checking: boolean;
  submitting: boolean;
  starting: boolean;
  startedAt: number | null;
  durationMs: number | null;
  serverCamera: boolean;
  report: Report | null;
  reportError: string;
};

const initialForm = (): FormState => ({
  jobTitle: "",
  company: "",
  jdText: "",
  resumeText: "",
  speechMode: "B1",
  cameraOn: false,
  consent: false,
});

function initialState(): AppState {
  return {
    ...initialLive(),
    form: initialForm(),
    presetId: "",
    typeOrder: [],
    jdFileName: "",
    resumeFileName: "",
    errors: {},
    sessionId: null,
    eventsUrl: "",
    audioUrl: "",
    eventsTicket: "",
    audioTicket: "",
    deviceId: "",
    mics: [],
    micsLoaded: false,
    micNamed: false,
    micPassedDeviceId: null,
    micMessage: "",
    micLevel: 0,
    voiceLive: false,
    checking: false,
    submitting: false,
    starting: false,
    startedAt: null,
    durationMs: null,
    serverCamera: false,
    report: null,
    reportError: "",
  };
}

type SessionActions = {
  setField: (key: keyof FormState, value: string | boolean) => void;
  applyPreset: (id: string) => void;
  toggleType: (type: QuestionType, checked: boolean) => void;
  parseFile: (target: "jd" | "resume", file: File) => Promise<void>;
  submit: () => Promise<void>;
  setDevice: (id: string) => void;
  allowMic: () => Promise<void>;
  checkMic: () => Promise<void>;
  retry: () => Promise<void>;
  editJob: () => void;
  start: () => Promise<void>;
  endInterview: () => Promise<void>;
  toggleMic: () => Promise<void>;
  practiceAnother: () => void;
  clearBanner: () => void;
  showBanner: (message: string) => void;
  showPreview: (page: PreviewPage) => void;
};

const SessionContext = createContext<{ state: AppState; actions: SessionActions } | null>(null);

export function useSession() {
  const value = useContext(SessionContext);
  if (!value) throw new Error("Session missing");
  return value;
}

function turnOf(event: ServerEvent) {
  return event.turnId || (typeof event.payload?.turnId === "string" ? event.payload.turnId : "");
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState(initialState);
  const stateRef = useRef(state);
  stateRef.current = state;
  const eventsWs = useRef<WebSocket | null>(null);
  const audioWs = useRef<WebSocket | null>(null);
  const player = useRef(new PlayerQueue());
  const audioCtx = useRef<AudioContext | null>(null);
  const stopMic = useRef<(() => void) | null>(null);
  const clientSeq = useRef(0);
  const pingTimer = useRef(0);
  const micRun = useRef(0);
  const micTicket = useRef(0);
  const unlockingMic = useRef(false);
  const voicedMs = useRef(0);
  const bargeFor = useRef<string | null>(null);
  const levelPosted = useRef(-1);
  const levelHeld = useRef(0);
  const micWanted = useRef(true);
  const closingSpoken = useRef(false);
  const ttsBeganAfterEnd = useRef(false);
  const terminalAt = useRef(0);
  const enteredReview = useRef(false);
  const reviewTimer = useRef(0);
  const reviewFallback = useRef(0);

  function patch(partial: Partial<AppState>) {
    setState((current) => ({ ...current, ...partial }));
  }

  function closeEvents() {
    window.clearInterval(pingTimer.current);
    if (eventsWs.current) {
      eventsWs.current.onclose = null;
      eventsWs.current.close();
      eventsWs.current = null;
    }
  }

  function closeAudioSocket() {
    if (audioWs.current) {
      audioWs.current.onclose = null;
      audioWs.current.close();
      audioWs.current = null;
    }
  }

  function stopCapture() {
    stopMic.current?.();
    stopMic.current = null;
    levelPosted.current = -1;
    levelHeld.current = 0;
    if (stateRef.current.voiceLive || stateRef.current.micLevel > 0) {
      patch({ voiceLive: false, micLevel: 0 });
    }
  }

  function publishLevel(raw: number) {
    const shown = heardLevel(raw);
    const next = shown >= levelHeld.current ? shown : levelHeld.current * 0.7;
    const resting = next < 0.04 ? 0 : next;
    levelHeld.current = resting;
    const percent = Math.round(resting * 100);
    if (percent === levelPosted.current) return;
    levelPosted.current = percent;
    patch({ micLevel: resting });
  }

  function onMicFrame(pcm: ArrayBuffer, rms: number) {
    const live = stateRef.current;
    const socketOpen = !live.ending && audioWs.current?.readyState === WebSocket.OPEN;
    if (socketOpen && micWanted.current) {
      audioWs.current?.send(pcm);
    } else if (live.voiceLive) {
      levelPosted.current = -1;
      levelHeld.current = 0;
      patch({ voiceLive: false, micLevel: 0 });
    }
    if (!micWanted.current || live.speechMode !== "B1" || live.aiState !== "SPEAKING" || !live.turnId || bargeFor.current === live.turnId) {
      if (live.aiState !== "SPEAKING") voicedMs.current = 0;
      return;
    }
    if (rms >= 0.05) {
      voicedMs.current += 40;
      if (voicedMs.current >= 300) {
        bargeFor.current = live.turnId;
        clientSeq.current += 1;
        sendEvent({
          type: "BARGE_IN",
          clientSeq: clientSeq.current,
          payload: { turnId: live.turnId, lastPlayedAudioSeq: player.current.lastPlayedAudioSeq },
        });
        player.current.stop(true);
      }
    } else {
      voicedMs.current = 0;
    }
  }

  async function openMic() {
    const ctx = audioCtx.current;
    if (!ctx || stateRef.current.ending || !micWanted.current) return;
    if (stopMic.current) return;
    try {
      await ctx.resume();
      const capture = await startCapture(ctx, stateRef.current.deviceId, onMicFrame, publishLevel);
      if (!micWanted.current || stateRef.current.ending) {
        capture.stop();
        return;
      }
      stopMic.current = capture.stop;
      levelPosted.current = -1;
      patch({ voiceLive: audioWs.current?.readyState === WebSocket.OPEN, micLevel: 0 });
    } catch (err) {
      patch({ banner: micErrorText(err), voiceLive: false, micLevel: 0 });
    }
  }

  function dropConnection() {
    closeEvents();
    closeAudioSocket();
    stopCapture();
    player.current.close();
    audioCtx.current?.close().catch(() => undefined);
    audioCtx.current = null;
    window.clearInterval(reviewTimer.current);
    window.clearTimeout(reviewFallback.current);
  }

  function leaveToSetup(banner = "") {
    dropConnection();
    enteredReview.current = false;
    setState((current) => ({
      ...current,
      ...initialLive(),
      form: current.form,
      typeOrder: current.typeOrder,
      jdFileName: current.jdFileName,
      resumeFileName: current.resumeFileName,
      screen: "setup",
      banner,
      sessionId: null,
      deviceId: current.deviceId,
      mics: current.mics,
      micLevel: 0,
      voiceLive: false,
    }));
  }

  function sendEvent(frame: object) {
    if (eventsWs.current?.readyState === WebSocket.OPEN) eventsWs.current.send(JSON.stringify(frame));
  }

  player.current.onPlaybackDone = (turnId) => {
    clientSeq.current += 1;
    sendEvent({ type: "PLAYBACK_DONE", clientSeq: clientSeq.current, payload: { turnId } });
  };

  function maybeLeave() {
    const current = stateRef.current;
    const terminal = current.reportStatus === "READY" || current.reportStatus === "EMPTY" || current.reportStatus === "FAILED";
    if (!terminal || enteredReview.current || current.screen === "review") return;
    if (!player.current.idle) return;
    const waited = Date.now() - terminalAt.current;
    const noAudio = current.ending && !ttsBeganAfterEnd.current && waited > 1500;
    if (!closingSpoken.current && !noAudio) return;
    enteredReview.current = true;
    window.clearInterval(reviewTimer.current);
    window.clearTimeout(reviewFallback.current);
    stopCapture();
    closeEvents();
    closeAudioSocket();
    player.current.close();
    audioCtx.current?.close().catch(() => undefined);
    audioCtx.current = null;
    patch({ screen: "review" });
  }

  function noteTerminal(status: string) {
    if ((status === "READY" || status === "EMPTY" || status === "FAILED") && !terminalAt.current) {
      terminalAt.current = Date.now();
    }
  }

  function onServerEvent(event: ServerEvent) {
    if (event.type === "TTS_BEGIN") {
      const turnId = turnOf(event);
      player.current.beginTurn(turnId);
      if (stateRef.current.ending) ttsBeganAfterEnd.current = true;
      return;
    }
    if (event.type === "TTS_END") {
      const lastSeq = event.payload?.lastSeq;
      player.current.endTurn(Boolean(event.payload?.cancelled), typeof lastSeq === "number" ? lastSeq : -1);
      if (stateRef.current.ending) closingSpoken.current = true;
      maybeLeave();
      return;
    }
    setState((current) => {
      const next = { ...current, ...reduceEvent(current, event) };
      if (next.reportStatus !== current.reportStatus) noteTerminal(next.reportStatus);
      if (next.planStatus === "INVALID_JOB" && current.screen === "check" && current.planStatus !== "INVALID_JOB") {
        const message = next.planMessage || "k:jobInvalid";
        queueMicrotask(() => leaveToSetup(message));
      }
      if (next.ending && !current.ending) queueMicrotask(() => armReviewWatch());
      return next;
    });
    if (event.type === "REPORT_STATUS") queueMicrotask(maybeLeave);
  }

  function armReviewWatch() {
    window.clearInterval(reviewTimer.current);
    window.clearTimeout(reviewFallback.current);
    reviewTimer.current = window.setInterval(maybeLeave, 300);
    reviewFallback.current = window.setTimeout(() => {
      closingSpoken.current = true;
      player.current.stop(false);
      maybeLeave();
    }, 12000);
  }

  function openEvents(url: string, ticket: string) {
    closeEvents();
    const socket = new WebSocket(withTicket(url, ticket));
    eventsWs.current = socket;
    socket.onopen = () => {
      clientSeq.current += 1;
      sendEvent({ type: "CLIENT_READY", clientSeq: clientSeq.current, payload: { clientVersion: "demo-v1" } });
      pingTimer.current = window.setInterval(() => {
        clientSeq.current += 1;
        sendEvent({ type: "PING", clientSeq: clientSeq.current, payload: { at: new Date().toISOString() } });
      }, 15000);
    };
    socket.onmessage = (message) => {
      if (typeof message.data !== "string") return;
      try {
        onServerEvent(JSON.parse(message.data) as ServerEvent);
      } catch {
        /* ignore malformed frames */
      }
    };
  }

  function openAudio(url: string, ticket: string) {
    return new Promise<void>((resolve, reject) => {
      let settled = false;
      const socket = new WebSocket(withTicket(url, ticket));
      audioWs.current = socket;
      const timer = window.setTimeout(() => {
        if (settled) return;
        settled = true;
        reject(new Error("k:voiceFail"));
      }, 8000);
      socket.onopen = () => {
        if (settled) return;
        settled = true;
        window.clearTimeout(timer);
        resolve();
      };
      socket.onclose = () => {
        if (audioWs.current !== socket) return;
        levelPosted.current = -1;
        levelHeld.current = 0;
        patch({ voiceLive: false, micLevel: 0 });
      };
      socket.onerror = () => {
        if (settled) return;
        settled = true;
        window.clearTimeout(timer);
        reject(new Error("k:voiceFail"));
      };
      socket.onmessage = (message) => {
        if (typeof message.data !== "string") return;
        let frame: ServerEvent & { seq?: number; encoding?: string; dataBase64?: string };
        try {
          frame = JSON.parse(message.data);
        } catch {
          return;
        }
        if (frame.type === "TTS_CHUNK") {
          const result = player.current.pushChunk(frame);
          if (result === "bad-encoding") patch({ banner: "k:voiceFormat" });
          return;
        }
        onServerEvent(frame);
      };
    });
  }

  useEffect(() => {
    if (state.screen !== "check" || !state.sessionId) return;
    let stop = false;
    const tick = async () => {
      const id = stateRef.current.sessionId;
      if (!id || stop) return;
      try {
        const data = await getSession(id);
        if (stop || stateRef.current.sessionId !== id) return;
        setState((current) => ({
          ...current,
          planStatus: data.planStatus,
          speechMode: data.speechMode || current.speechMode,
          speechModeReason: data.speechModeReason || current.speechModeReason,
        }));
        if (data.planStatus === "INVALID_JOB") {
          leaveToSetup("k:jobInvalid");
        }
      } catch (err) {
        if (err instanceof ApiError && err.code === "SESSION_NOT_FOUND") patch({ banner: err.message });
      }
    };
    void tick();
    const timer = window.setInterval(() => void tick(), 2000);
    return () => {
      stop = true;
      window.clearInterval(timer);
    };
  }, [state.screen, state.sessionId]);

  useEffect(() => {
    if (state.screen !== "review" || !state.sessionId) return;
    let stop = false;
    const tick = async () => {
      const id = stateRef.current.sessionId;
      if (!id) return;
      try {
        const data = await getReport(id);
        if (stop) return;
        const message = data.error?.message || data.message || "";
        setState((current) => ({
          ...current,
          reportStatus: data.reportStatus,
          report: data.report ?? null,
          reportError: message,
          speechMode: data.report?.speechMode || current.speechMode,
          speechModeReason: data.report?.speechModeReason || current.speechModeReason,
        }));
        if (data.reportStatus === "READY" || data.reportStatus === "EMPTY" || data.reportStatus === "FAILED") stop = true;
      } catch (err) {
        if (err instanceof ApiError) patch({ banner: err.message });
      }
    };
    void tick();
    const timer = window.setInterval(() => {
      if (!stop) void tick();
    }, 1500);
    return () => {
      stop = true;
      window.clearInterval(timer);
    };
  }, [state.screen, state.sessionId]);

  function storeMics(devices: MediaDeviceInfo[], preferred = "", notice = "") {
    const mics = devices.map((device, index) => ({ id: device.deviceId, label: device.label || `Microphone ${index + 1}` }));
    setState((current) => {
      if (current.screen !== "check") return current;
      const deviceId = preferredMicrophoneId(mics.map((mic) => mic.id), preferred, current.deviceId);
      const passed = current.micPassedDeviceId === deviceId ? current.micPassedDeviceId : null;
      const named = devices.some((device) => device.label);
      let micMessage = notice || current.micMessage;
      if (!passed && current.micPassedDeviceId) micMessage = "k:checkThisMic";
      if (named && (micMessage === "k:micBlocked" || micMessage === "k:micMissing" || micMessage === "k:micFail" || micMessage === "k:micUnsupported")) micMessage = "";
      return { ...current, mics, deviceId, micsLoaded: true, micNamed: named, micPassedDeviceId: passed, micMessage };
    });
  }

  async function microphoneDenied() {
    if (!navigator.permissions?.query) return false;
    try {
      const status = await navigator.permissions.query({ name: "microphone" as PermissionName });
      return status.state === "denied";
    } catch {
      return false;
    }
  }

  async function loadMics(preferred = "", mode: "list" | "ask" = "list") {
    const ticket = micTicket.current + 1;
    micTicket.current = ticket;
    try {
      let devices = mode === "ask" ? [] : await listMicrophones();
      if (micTicket.current !== ticket) return;
      let notice = "";
      // Opening the microphone only happens from the allow button. Entering the page just lists devices.
      if (mode === "ask") {
        if (await microphoneDenied()) {
          notice = "k:micBlocked";
        } else {
          notice = await unlockMicrophones();
          if (micTicket.current !== ticket) return;
          devices = await listMicrophones();
          if (micTicket.current !== ticket) return;
          if (!notice && labelsHidden(devices)) {
            await new Promise((resolve) => window.setTimeout(resolve, 200));
            if (micTicket.current !== ticket) return;
            devices = await listMicrophones();
            if (micTicket.current !== ticket) return;
          }
          if (!labelsHidden(devices)) notice = "";
        }
      }
      if (micTicket.current !== ticket) return;
      storeMics(devices, preferred, notice);
    } catch {
      if (micTicket.current !== ticket) return;
      storeMics([], preferred, mode === "ask" ? "k:micFail" : "");
    }
  }

  const loadMicsRef = useRef(loadMics);
  loadMicsRef.current = loadMics;

  useEffect(() => {
    if (state.screen !== "check" || !state.sessionId) return;
    if (import.meta.env.DEV && new URLSearchParams(location.search).has("preview")) return;
    let active = true;
    const onChange = () => {
      if (active && !unlockingMic.current) void loadMicsRef.current();
    };
    navigator.mediaDevices?.addEventListener("devicechange", onChange);
    void loadMicsRef.current("", "list");
    return () => {
      active = false;
      micTicket.current += 1;
      navigator.mediaDevices?.removeEventListener("devicechange", onChange);
    };
  }, [state.screen, state.sessionId]);

  const actions = useMemo<SessionActions>(() => ({
    setField(key, value) {
      setState((current) => {
        const form = { ...current.form, [key]: value };
        if (key === "cameraOn" && value === false) form.consent = false;
        const errors = { ...current.errors };
        if (key === "jobTitle") delete errors.title;
        if (key === "jdText") delete errors.jd;
        if (key === "cameraOn" || key === "consent") delete errors.camera;
        return { ...current, form, errors };
      });
    },
    applyPreset(id) {
      const preset = SAMPLE_CASES.find((item) => item.id === id);
      setState((current) => {
        if (!preset) return { ...current, presetId: "" };
        return {
          ...current,
          presetId: id,
          errors: {},
          resumeFileName: "",
          typeOrder: ["BEHAVIOURAL", "TECHNICAL"],
          form: {
            ...current.form,
            jobTitle: preset.jobTitle,
            company: preset.company,
            jdText: preset.jdText,
            resumeText: preset.resumeText,
            cameraOn: false,
            consent: false,
          },
        };
      });
    },
    toggleType(type, checked) {
      setState((current) => {
        const typeOrder = current.typeOrder.filter((item) => item !== type);
        if (checked) typeOrder.push(type);
        const errors = { ...current.errors };
        delete errors.types;
        return { ...current, typeOrder, errors };
      });
    },
    async parseFile(target, file) {
      const nameKey = target === "jd" ? "jdFileName" : "resumeFileName";
      const field = target === "jd" ? "jdText" : "resumeText";
      patch({ [nameKey]: "k:reading" });
      try {
        const data = await parseDocument(file);
        if (data.parseStatus === "FAILED") {
          patch({ [nameKey]: "", banner: data.message || "k:fileFail" });
          return;
        }
        setState((current) => ({
          ...current,
          [nameKey]: file.name,
          banner: data.truncated ? "k:fileShort" : "",
          form: { ...current.form, [field]: data.text || "" },
        }));
      } catch (err) {
        patch({ [nameKey]: "", banner: err instanceof ApiError ? err.message : "k:fileFail" });
      }
    },
    async submit() {
      const current = stateRef.current;
      const errors: Record<string, string> = {};
      if (!current.form.jobTitle.trim()) errors.title = "k:errTitle";
      if (!current.form.jdText.trim()) errors.jd = "k:errJd";
      if (!current.typeOrder.length) errors.types = "k:errTypes";
      if (current.form.cameraOn && !current.form.consent) errors.camera = "k:errCamera";
      if (Object.keys(errors).length) {
        patch({ errors });
        return;
      }
      patch({ submitting: true, banner: "" });
      try {
        const data = await createSession({
          jobTitle: current.form.jobTitle.trim(),
          company: current.form.company.trim(),
          jdText: current.form.jdText.trim(),
          resumeText: current.form.resumeText.trim(),
          questionTypes: current.typeOrder,
          speechMode: current.form.speechMode,
          cameraEnabled: current.form.cameraOn,
        });
        enteredReview.current = false;
        closingSpoken.current = false;
        ttsBeganAfterEnd.current = false;
        terminalAt.current = 0;
        setState((prev) => ({
          ...prev,
          submitting: false,
          screen: "check",
          sessionId: data.sessionId,
          eventsUrl: data.connections.eventsUrl,
          audioUrl: data.connections.audioUrl,
          eventsTicket: data.tickets.eventsTicket,
          audioTicket: data.tickets.audioTicket,
          planStatus: data.planStatus,
          speechMode: data.speechMode,
          speechModeReason: data.speechModeReason,
          lastServerSeq: 0,
          banner: "",
        }));
        openEvents(data.connections.eventsUrl, data.tickets.eventsTicket);
      } catch (err) {
        patch({ submitting: false, banner: err instanceof ApiError ? err.message : "k:createFail" });
      }
    },
    async allowMic() {
      unlockingMic.current = true;
      try {
        await loadMicsRef.current("", "ask");
      } finally {
        unlockingMic.current = false;
      }
    },
    setDevice(id) {
      micRun.current += 1;
      setState((current) => ({
        ...current,
        deviceId: id,
        micPassedDeviceId: current.micPassedDeviceId === id ? current.micPassedDeviceId : null,
        micMessage: current.micPassedDeviceId === id ? current.micMessage : "k:checkThisMic",
      }));
    },
    async checkMic() {
      const run = micRun.current + 1;
      micRun.current = run;
      patch({ checking: true, micMessage: "k:listeningNow" });
      const result = await runMicCheck(stateRef.current.deviceId, (level) => patch({ micLevel: Math.min(1, level * 4) }), () => micRun.current !== run);
      if (micRun.current !== run) return;
      await loadMicsRef.current(result.deviceId);
      patch({
        checking: false,
        micLevel: 0,
        micPassedDeviceId: result.ok ? result.deviceId || stateRef.current.deviceId : null,
        micMessage: result.message,
        deviceId: result.deviceId || stateRef.current.deviceId,
      });
    },
    async retry() {
      const id = stateRef.current.sessionId;
      if (!id) return;
      try {
        const data = await retryPlan(id);
        patch({ planStatus: (data.planStatus as AppState["planStatus"]) || "GENERATING", planMessage: "", banner: "" });
      } catch (err) {
        const message = err instanceof ApiError ? err.message : "k:planFail";
        if (err instanceof ApiError && err.code === "INVALID_JOB") leaveToSetup(message);
        else patch({ banner: message });
      }
    },
    editJob() {
      leaveToSetup();
    },
    async start() {
      const current = stateRef.current;
      if (!current.sessionId || current.starting) return;
      patch({ starting: true, banner: "" });
      const ctx = new AudioContext();
      audioCtx.current = ctx;
      await ctx.resume();
      player.current.attach(ctx);
      let started = false;
      try {
        const data = await startSession(current.sessionId);
        started = true;
        closingSpoken.current = false;
        ttsBeganAfterEnd.current = false;
        terminalAt.current = 0;
        enteredReview.current = false;
        voicedMs.current = 0;
        bargeFor.current = null;
        setState((prev) => ({
          ...prev,
          starting: false,
          screen: "interview",
          startedAt: Date.parse(data.startedAt),
          durationMs: data.durationMs,
          serverCamera: data.cameraEnabled,
          totalSlots: data.questionCount || prev.totalSlots,
          aiText: "",
          userText: "",
          lines: [],
          aiState: "",
          turnKind: "",
          ending: false,
          reportStatus: "",
          banner: "",
          voiceLive: false,
          micLevel: 0,
        }));
        await openAudio(current.audioUrl, current.audioTicket);
        micWanted.current = true;
        await openMic();
      } catch (err) {
        const message = err instanceof ApiError ? err.message : err instanceof Error ? err.message : "k:startFail";
        if (started) leaveToSetup("k:expired");
        else {
          player.current.close();
          ctx.close().catch(() => undefined);
          audioCtx.current = null;
          patch({ starting: false, banner: message });
        }
      }
    },
    async toggleMic() {
      if (stateRef.current.ending || stateRef.current.screen !== "interview") return;
      if (stateRef.current.voiceLive) {
        micWanted.current = false;
        stopCapture();
        return;
      }
      micWanted.current = true;
      if (stopMic.current) {
        stopMic.current();
        stopMic.current = null;
      }
      if (!audioCtx.current) {
        patch({ voiceLive: true, micLevel: 0.72 });
        return;
      }
      await openMic();
    },
    async endInterview() {
      const id = stateRef.current.sessionId;
      if (!id) return;
      try {
        await endSession(id);
        stopCapture();
        setState((current) => ({ ...current, ending: true }));
        armReviewWatch();
      } catch (err) {
        patch({ banner: err instanceof ApiError ? err.message : "k:endFail" });
      }
    },
    practiceAnother() {
      leaveToSetup();
    },
    clearBanner() {
      patch({ banner: "" });
    },
    showBanner(message: string) {
      patch({ banner: message });
    },
    showPreview(page) {
      setState((current) => withPreview(current, page));
    },
  }), []);

  useEffect(() => {
    if (!import.meta.env.DEV || !new URLSearchParams(location.search).has("preview")) return;
    const at = new URLSearchParams(location.search).get("at") || "setup";
    const orb = new URLSearchParams(location.search).get("state");
    const page: PreviewPage = at === "check"
      ? "check"
      : at === "video"
        ? "video"
        : at === "interview"
          ? orb === "thinking" ? "thinking" : orb === "listening" ? "listening" : "speaking"
          : at === "empty" || at === "fail" || at === "review"
            ? at
            : "setup";
    setState((current) => withPreview(current, page));
  }, []);

  return <SessionContext.Provider value={{ state, actions }}>{children}</SessionContext.Provider>;
}
