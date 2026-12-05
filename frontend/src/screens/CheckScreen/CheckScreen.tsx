import { useEffect, useState } from "react";
import { LanguageSwitch } from "../../components/LanguageSwitch";
import { useCopy, useLocale } from "../../i18n/locale";
import { useSession } from "../../state/session";

function useElapsedSeconds(running: boolean) {
  const [seconds, setSeconds] = useState(0);
  useEffect(() => {
    if (!running) {
      setSeconds(0);
      return;
    }
    const started = Date.now();
    setSeconds(0);
    const id = window.setInterval(() => {
      setSeconds(Math.floor((Date.now() - started) / 1000));
    }, 250);
    return () => window.clearInterval(id);
  }, [running]);
  return seconds;
}

export function CheckScreen() {
  const { state, actions } = useSession();
  const { t } = useLocale();
  const copy = useCopy();
  const preparing = state.planStatus !== "READY" && state.planStatus !== "FAILED" && state.planStatus !== "INVALID_JOB";
  const elapsed = useElapsedSeconds(preparing);
  const role = state.form.company.trim()
    ? t("roleAt", { title: state.form.jobTitle.trim(), company: state.form.company.trim() })
    : state.form.jobTitle.trim();
  let gate = "";
  if (state.planStatus !== "READY") {
    gate = state.planStatus === "FAILED"
      ? t("planFail")
      : preparing
        ? t("questionsWaitingWait", { seconds: elapsed })
        : t("questionsWaiting");
  } else if (!state.deviceId) gate = state.mics.length === 0 ? (state.micsLoaded ? t("allowMicHelp") : t("findingMic")) : t("chooseMic");
  else if (state.micPassedDeviceId !== state.deviceId) gate = t("checkMicGate");
  const planCopy = state.planStatus === "READY"
    ? t("questionsReady")
    : state.planStatus === "FAILED"
      ? (state.planMessage ? copy(state.planMessage) : t("planFail"))
      : preparing
        ? t("questionsPreparingWait", { seconds: elapsed })
        : t("questionsPreparing");

  return (
    <section className="sheet">
      <div className="sheet-bar"><LanguageSwitch /></div>
      {role && <p className="role-line">{role}</p>}
      <h1>{t("checkTitle")}</h1>
      <div className="stack">
        <p className="role-line">{t("channelNow", { mode: state.speechMode || state.form.speechMode })}</p>
        <ul className="rules">
          <li>{t("ruleOrder")}</li>
          <li>{(state.speechMode || state.form.speechMode) === "B2" ? t("ruleB2") : t("ruleB1")}</li>
          <li>{t("ruleSource")}</li>
        </ul>
        {!state.form.resumeText.trim() && <p className="help">{t("noResume")}</p>}
        <div className="panel">
          <h2>{t("microphone")}</h2>
          <label htmlFor={state.mics.length > 0 ? "mic-select" : "mic-allow"}>{t("device")}</label>
          {state.mics.length > 0 ? (
            <select id="mic-select" className="field" value={state.deviceId} onChange={(event) => actions.setDevice(event.target.value)}>
              {state.mics.map((mic) => <option key={mic.id || mic.label} value={mic.id}>{mic.label}</option>)}
            </select>
          ) : !state.micsLoaded ? (
            <p id="mic-allow" className="help">{t("findingMic")}</p>
          ) : null}
          {state.micsLoaded && !state.micNamed && (
            <>
              <p className="help">{t("allowMicHelp")}</p>
              <button id="mic-allow" type="button" className="btn btn-primary" onClick={() => void actions.allowMic()}>{t("allowMic")}</button>
            </>
          )}
          <div className="meter" aria-hidden="true"><span style={{ transform: `scaleX(${state.micLevel})` }} /></div>
          <button type="button" className="btn btn-upload" disabled={state.checking || !state.deviceId} onClick={() => void actions.checkMic()}>
            {state.checking ? t("checking") : t("checkMic")}
          </button>
          <p className="help" role="status">{copy(state.micMessage)}</p>
        </div>
        <div className="plan">
          <span className="status-dot" data-status={state.planStatus || "GENERATING"} />
          <p className={preparing ? "plan-wait" : undefined}>{planCopy}</p>
          {state.planStatus === "FAILED" && <button type="button" className="btn btn-quiet" onClick={() => void actions.retry()}>{t("retry")}</button>}
        </div>
        <div className="field-block">
          <button type="button" className="btn btn-primary" disabled={Boolean(gate) || state.starting} onClick={() => void actions.start()}>
            {state.starting ? t("starting") : t("start")}
          </button>
          <p className={preparing ? "help plan-wait" : "help"}>{gate}</p>
          <button type="button" className="btn btn-quiet" onClick={actions.editJob}>{t("editJob")}</button>
        </div>
      </div>
    </section>
  );
}
