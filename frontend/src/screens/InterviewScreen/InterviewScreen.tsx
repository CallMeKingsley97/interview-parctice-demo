import { useEffect, useRef, useState } from "react";
import { Orb } from "../../components/Orb";
import { LanguageSwitch } from "../../components/LanguageSwitch";
import { cueDeck } from "../../features/interview/cueCards";
import { CuePanel } from "../../features/interview/CuePanel";
import { IntroPanel } from "../../features/interview/IntroPanel";
import { selfIntro } from "../../features/interview/selfIntro";
import { useCamera } from "../../features/camera/useCamera";
import { useLocale } from "../../i18n/locale";
import type { MessageKey } from "../../i18n/messages";
import { formatLatencySeconds, latencyTone, type LatencyKind } from "../../state/latency";
import { phaseCopy } from "../../state/reduce";
import { useSession } from "../../state/session";

const STAGE_TITLE: Record<string, MessageKey> = {
  INTRODUCTORY: "stageIntroductory",
  BEHAVIOURAL: "stageBehavioural",
  TECHNICAL: "stageTechnical",
};

const STAGE_NOTE: Record<string, MessageKey> = {
  INTRODUCTORY: "stageIntroductoryNote",
  BEHAVIOURAL: "stageBehaviouralNote",
  TECHNICAL: "stageTechnicalNote",
};

function stageClass(hasCue: boolean, hasIntro: boolean) {
  return ["stage-main", hasCue ? "has-cue" : "", hasIntro ? "has-intro" : ""].filter(Boolean).join(" ");
}

function LatencyChip({ kind, label, ms, unit }: { kind: LatencyKind; label: string; ms: number | null; unit: string }) {
  if (ms == null) return null;
  const seconds = formatLatencySeconds(ms);
  return <span className={`latency-read latency-${latencyTone(kind, ms)}`} aria-label={`${label} ${seconds} ${unit}`}>{label} {seconds} {unit}</span>;
}

function formatClock(ms: number) {
  const total = Math.floor(Math.max(0, ms) / 1000);
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, "0")}`;
}

export function InterviewScreen() {
  const { state, actions } = useSession();
  const { locale, t } = useLocale();
  const camera = useCamera(state.sessionId, state.startedAt, state.ending);
  const [now, setNow] = useState(Date.now());
  const [confirming, setConfirming] = useState(false);
  const [showReference, setShowReference] = useState(locale === "zh");
  const phase = phaseCopy(state);
  const stageName = STAGE_TITLE[phase.questionType] ? t(STAGE_TITLE[phase.questionType]) : "";
  const stageNote = STAGE_NOTE[phase.questionType] ? t(STAGE_NOTE[phase.questionType]) : "";
  let progressTitle = stageName;
  let progressNote = stageNote;
  if (phase.kind === "opening") {
    progressTitle = t("opening");
    progressNote = t("stageOpeningNote");
  } else if (phase.kind === "closing") {
    progressTitle = t("closing");
    progressNote = t("stageClosingNote");
  } else if (phase.kind === "clarification") {
    progressTitle = stageName || t("clarifying");
    progressNote = t("stageClarifyNote");
  } else if (phase.kind === "followUp") {
    progressTitle = stageName || t("followUp");
    progressNote = t("stageFollowNote");
  } else if (!phase.slotNo) {
    progressTitle = t("stageSoon");
    progressNote = t("stageSoonNote");
  }
  const progressTotal = phase.totalSlots;
  const progressSlot = phase.kind === "closing" ? progressTotal : phase.kind === "opening" || !phase.slotNo ? 0 : phase.slotNo;
  const progressRatio = progressTotal > 0 ? Math.min(1, progressSlot / progressTotal) : phase.kind === "closing" ? 1 : 0;
  const progressCount = progressTotal > 0 && phase.kind !== "opening" && (phase.kind === "closing" || phase.slotNo > 0)
    ? t("slotCount", { slot: progressSlot, total: progressTotal })
    : "";
  const progressText = [progressTitle, progressNote, progressCount].filter(Boolean).join(" ");
  const left = state.startedAt != null && state.durationMs != null ? Math.max(0, state.startedAt + state.durationMs - now) : null;
  const intro = selfIntro(state.form.resumeText, state.form.jobTitle);
  const hasCue = Boolean(cueDeck(state.presetId, state.form.jobTitle));
  const scroller = useRef<HTMLDivElement>(null);
  const stick = useRef(true);
  const [away, setAway] = useState(false);

  function pinned(node: HTMLDivElement) {
    return node.scrollHeight - node.scrollTop - node.clientHeight < 24;
  }

  function onScroll() {
    const node = scroller.current;
    if (!node) return;
    const atEnd = pinned(node);
    stick.current = atEnd;
    setAway(!atEnd);
  }

  function jumpDown() {
    const node = scroller.current;
    if (!node) return;
    node.scrollTop = node.scrollHeight;
    stick.current = true;
    setAway(false);
  }

  useEffect(() => {
    setShowReference(locale === "zh");
  }, [locale]);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 250);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    const node = scroller.current;
    if (!node || !stick.current) return;
    node.scrollTop = node.scrollHeight;
  }, [state.lines]);

  useEffect(() => {
    if (!state.serverCamera) {
      camera.stop();
      return;
    }
    camera.start().catch(() => actions.showBanner("k:cameraBlocked"));
    // Open when this interview enables the camera, and close when it does not.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [state.serverCamera]);

  return (
    <section className="stage">
      <header className="stage-head">
        <div>
          <h1>{state.form.jobTitle}</h1>
          {state.form.company && <p className="live-company">{state.form.company}</p>}
          <div className="stage-tools">
            <LanguageSwitch />
            <button type="button" className="ref-toggle" aria-pressed={showReference} onClick={() => setShowReference((open) => !open)}>{t("reference")}</button>
          </div>
        </div>
        <div className="stage-meta">
          <div className="timer-row">
            <span className="mode-pill">{state.speechMode === "B2" ? t("live") : t("standard")}</span>
            <div className="timer">
              <svg viewBox="0 0 16 16" aria-hidden="true"><circle cx="8" cy="8" r="6" fill="none" stroke="currentColor" strokeWidth="1.4" /><path d="M8 4.5V8l2.2 1.4" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" /></svg>
              <span>{left == null ? "" : formatClock(left)}</span>
            </div>
          </div>
          <div className="link-row" role="status" aria-label={t("linkStatus")}>
            <span className={state.pageLink === "down" ? "link-bad" : state.pageLink === "up" ? "link-ok" : "link-wait"}>
              <i aria-hidden="true" />
              {t("pageLink")} {state.pageLink === "up" ? t("linkUp") : state.pageLink === "down" ? t("linkDown") : t("linkWait")}
            </span>
            <span className={state.speechLink === "up" ? "link-ok" : "link-bad"}>
              <i aria-hidden="true" />
              {t("speechLink")} {state.speechLink === "up" ? t("linkUp") : t("linkDown")}
            </span>
          </div>
          {(state.captionLatencyMs != null || state.replyLatencyMs != null || state.previousCaptionLatencyMs != null) && (
            <div className="latency-row">
              <LatencyChip kind="caption" label={t("captionLatency")} ms={state.captionLatencyMs} unit={locale === "zh" ? "秒" : "s"} />
              <LatencyChip kind="reply" label={t("replyLatency")} ms={state.replyLatencyMs} unit={locale === "zh" ? "秒" : "s"} />
              <LatencyChip kind="caption" label={t("priorCaption")} ms={state.previousCaptionLatencyMs} unit={locale === "zh" ? "秒" : "s"} />
            </div>
          )}
          <div className="interview-progress">
            <div className="progress-top">
              <p className="progress-stage">{progressTitle}</p>
              {progressCount && <p className="progress-count">{progressCount}</p>}
            </div>
            <p className="progress-note">{progressNote}</p>
            <div
              className="progress-track"
              role="progressbar"
              aria-valuemin={0}
              aria-valuemax={progressTotal || 1}
              aria-valuenow={progressSlot}
              aria-label={progressText}
            >
              <span style={{ transform: `scaleX(${progressRatio})` }} />
            </div>
          </div>
          {state.speechModeReason === "fallback" && <p className="fallback-line">{t("switched")}</p>}
        </div>
      </header>
      <div className={stageClass(hasCue, Boolean(intro))}>
        {intro ? <IntroPanel intro={intro} current={state.questionType === "INTRODUCTORY"} /> : null}
        <CuePanel presetId={state.presetId} jobTitle={state.form.jobTitle} questionType={state.questionType} />
        <div className="stage-speak">
        <Orb state={state.aiState} />
        <div className="transcript-wrap">
          <div ref={scroller} className="transcript" role="log" aria-live="polite" onScroll={onScroll}>
            {state.lines.map((line) => (
              line.role === "ai" ? (
                <div key={line.id} className="ai-block">
                  <p className="ai-line">{line.text}</p>
                  {showReference && line.referenceZh ? <p className="ai-ref" aria-hidden="true">{line.referenceZh}</p> : null}
                </div>
              ) : (
                <p key={line.id} className="user-line">{line.text}</p>
              )
            ))}
          </div>
          {away && (
            <button type="button" className="jump-down" onClick={jumpDown}>{t("jumpDown")}</button>
          )}
        </div>
        {state.ending && <p className="ending-note">{t("preparing")}</p>}
        </div>
      </div>
      <div className="stage-controls">
        <button
          type="button"
          className="ctrl-mic"
          aria-pressed={state.voiceLive}
          disabled={state.ending}
          onClick={() => void actions.toggleMic()}
        >
          <span className="visually-hidden">{state.voiceLive ? t("micMute") : t("micUnmute")}</span>
          <svg
            className="ctrl-mic-ring"
            viewBox="0 0 52 52"
            role={state.voiceLive ? "progressbar" : undefined}
            aria-hidden={state.voiceLive ? undefined : true}
            aria-valuemin={state.voiceLive ? 0 : undefined}
            aria-valuemax={state.voiceLive ? 100 : undefined}
            aria-valuenow={state.voiceLive ? Math.round(state.micLevel * 100) : undefined}
            aria-label={state.voiceLive ? t("micLevel") : undefined}
          >
            <circle className="ctrl-mic-track" cx="26" cy="26" r="22" fill="none" strokeWidth="3.5" />
            <circle
              className="ctrl-mic-level"
              cx="26"
              cy="26"
              r="22"
              fill="none"
              strokeWidth="3.5"
              pathLength={100}
              strokeDasharray={100}
              strokeDashoffset={100 - Math.round(state.micLevel * 100)}
              transform="rotate(-90 26 26)"
            />
          </svg>
          <svg className="ctrl-mic-icon" viewBox="0 0 24 24" aria-hidden="true">
            <path fill="currentColor" d="M12 14a3 3 0 0 0 3-3V7a3 3 0 1 0-6 0v4a3 3 0 0 0 3 3zm5-3a5 5 0 0 1-10 0H5a7 7 0 0 0 6 6.92V21h2v-3.08A7 7 0 0 0 19 11h-2z" />
            {!state.voiceLive && <path fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" d="M5 19 L19 5" />}
          </svg>
        </button>
        {state.serverCamera && (
          <button type="button" className="ctrl-cam" aria-pressed={camera.live} onClick={() => { if (camera.live) camera.stop(); else void camera.start().catch(() => actions.showBanner("k:cameraBlocked")); }}>
            <span className="visually-hidden">{camera.live ? t("cameraOff") : t("cameraOn")}</span>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M15 8.5V7a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2v-1.5l4.2 2.4A1 1 0 0 0 21 17V7a1 1 0 0 0-1.8-.6L15 8.5z" /></svg>
          </button>
        )}
        <button type="button" className="btn-end" disabled={state.ending} onClick={() => setConfirming(true)}>{t("end")}</button>
      </div>
      {camera.live ? (
        <div ref={camera.frameRef} className="pip" role="group" aria-label={t("moveCamera")} onPointerDown={camera.beginDrag}>
          <span className="pip-frame"><video ref={camera.videoRef} autoPlay playsInline muted /></span>
          <button type="button" className="pip-badge" aria-label={camera.full ? t("leaveFull") : t("enterFull")} onClick={camera.toggleFull}>
            <svg viewBox="0 0 16 16" aria-hidden="true"><path fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" d="M9.2 2.8h4v4M13.2 2.8 9.2 6.8M6.8 13.2h-4v-4M2.8 13.2l4-4" /></svg>
          </button>
        </div>
      ) : null}
      {confirming && (
        <dialog open className="confirm">
          <h2>{t("endAsk")}</h2>
          <p>{t("endBody")}</p>
          <div className="dialog-actions">
            <button type="button" className="btn btn-quiet" onClick={() => setConfirming(false)}>{t("keepGoing")}</button>
            <button type="button" className="btn btn-primary" onClick={() => { setConfirming(false); void actions.endInterview(); }}>{t("end")}</button>
          </div>
        </dialog>
      )}
    </section>
  );
}
