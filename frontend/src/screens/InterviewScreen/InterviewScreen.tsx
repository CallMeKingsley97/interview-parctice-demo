import { useEffect, useRef, useState } from "react";
import { Orb } from "../../components/Orb";
import { LanguageSwitch } from "../../components/LanguageSwitch";
import { useCamera } from "../../features/camera/useCamera";
import { useLocale } from "../../i18n/locale";
import type { MessageKey } from "../../i18n/messages";
import { phaseCopy } from "../../state/reduce";
import { useSession } from "../../state/session";

const TYPE_KEY: Record<string, MessageKey> = {
  INTRODUCTORY: "introductory",
  BEHAVIOURAL: "behavioural",
  TECHNICAL: "technical",
};

function formatClock(ms: number) {
  const total = Math.floor(Math.max(0, ms) / 1000);
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, "0")}`;
}

export function InterviewScreen() {
  const { state, actions } = useSession();
  const { t } = useLocale();
  const camera = useCamera(state.sessionId, state.startedAt, state.ending);
  const [now, setNow] = useState(Date.now());
  const [confirming, setConfirming] = useState(false);
  const phase = phaseCopy(state);
  const typeLabel = TYPE_KEY[phase.questionType] ? t(TYPE_KEY[phase.questionType]) : "";
  const progress = phase.kind === "opening" ? t("opening") : phase.kind === "closing" ? t("closing") : phase.slotNo && phase.totalSlots ? t("questionOf", { slot: phase.slotNo, total: phase.totalSlots }) : "";
  const phaseLabel = phase.kind === "clarification" ? t("clarifying") : phase.kind === "followUp" ? (typeLabel ? t("followTyped", { type: typeLabel }) : t("followUp")) : phase.kind === "question" ? typeLabel : "";
  const left = state.startedAt != null && state.durationMs != null ? Math.max(0, state.startedAt + state.durationMs - now) : null;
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
    const timer = window.setInterval(() => setNow(Date.now()), 250);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    const node = scroller.current;
    if (!node || !stick.current) return;
    node.scrollTop = node.scrollHeight;
  }, [state.lines]);

  useEffect(() => {
    if (!state.serverCamera) return;
    camera.start().catch(() => actions.showBanner("k:cameraBlocked"));
    // The camera opens once when this interview enables it.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [state.serverCamera]);

  return (
    <section className="stage">
      <header className="stage-head">
        <div>
          <h1>{state.form.jobTitle}</h1>
          {state.form.company && <p className="live-company">{state.form.company}</p>}
          <div className="stage-tools"><LanguageSwitch /></div>
        </div>
        <div className="stage-meta">
          <div className="timer-row">
            <span className="mode-pill">{state.speechMode === "B2" ? t("live") : t("standard")}</span>
            <div className="timer">
              <svg viewBox="0 0 16 16" aria-hidden="true"><circle cx="8" cy="8" r="6" fill="none" stroke="currentColor" strokeWidth="1.4" /><path d="M8 4.5V8l2.2 1.4" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" /></svg>
              <span>{left == null ? "" : formatClock(left)}</span>
            </div>
          </div>
          <p className="meta-line">{progress}</p>
          <p className="meta-line">{phaseLabel}</p>
          {state.speechModeReason === "fallback" && <p className="fallback-line">{t("switched")}</p>}
        </div>
      </header>
      <div className="stage-main">
        <Orb state={state.aiState} />
        <div className="transcript-wrap">
          <div ref={scroller} className="transcript" role="log" aria-live="polite" onScroll={onScroll}>
            {state.lines.map((line) => (
              <p key={line.id} className={line.role === "ai" ? "ai-line" : "user-line"}>{line.text}</p>
            ))}
          </div>
          {away && (
            <button type="button" className="jump-down" onClick={jumpDown}>{t("jumpDown")}</button>
          )}
        </div>
        {state.ending && <p className="ending-note">{t("preparing")}</p>}
      </div>
      <div className="stage-controls">
        <div className="ctrl-mic" role="status" aria-label={t("micOn")}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M12 14a3 3 0 0 0 3-3V7a3 3 0 1 0-6 0v4a3 3 0 0 0 3 3zm5-3a5 5 0 0 1-10 0H5a7 7 0 0 0 6 6.92V21h2v-3.08A7 7 0 0 0 19 11h-2z" /></svg>
        </div>
        {state.serverCamera && (
          <button type="button" className="ctrl-cam" aria-pressed={camera.live} onClick={() => { if (camera.live) camera.stop(); else void camera.start().catch(() => actions.showBanner("k:cameraBlocked")); }}>
            <span className="visually-hidden">{camera.live ? t("cameraOff") : t("cameraOn")}</span>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M15 8.5V7a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2v-1.5l4.2 2.4A1 1 0 0 0 21 17V7a1 1 0 0 0-1.8-.6L15 8.5z" /></svg>
          </button>
        )}
        <button type="button" className="btn-end" disabled={state.ending} onClick={() => setConfirming(true)}>{t("end")}</button>
      </div>
      {camera.live && (
        <button type="button" ref={camera.pipRef} className="pip" aria-label={camera.full ? t("leaveFull") : t("enterFull")} onClick={camera.toggleFull}>
          <span className="pip-frame"><video ref={camera.videoRef} autoPlay playsInline muted /></span>
          <span className="pip-badge" aria-hidden="true">
            <svg viewBox="0 0 16 16"><path fill="currentColor" d="M5.2 2.4c.3-.8 1.4-.8 1.7 0l.5 1.2h1.2c.9 0 1.3 1.1.6 1.7L8.2 6.2l.5 1.3c.3.8-.6 1.5-1.3.9L6 7.4l-1.4 1c-.7.6-1.6-.1-1.3-.9l.5-1.3-1-1c-.7-.6-.3-1.7.6-1.7h1.2l.6-1.1z" /></svg>
          </span>
        </button>
      )}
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
