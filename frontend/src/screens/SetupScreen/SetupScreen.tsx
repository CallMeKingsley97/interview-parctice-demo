import { useRef, useState } from "react";
import { LanguageSwitch } from "../../components/LanguageSwitch";
import { DURATION_MAX, DURATION_MIN } from "../../features/setup/duration";
import { SAMPLE_CASES } from "../../features/setup/presets";
import { useCopy, useLocale } from "../../i18n/locale";
import type { MessageKey } from "../../i18n/messages";
import { useSession } from "../../state/session";
import type { QuestionType } from "../../api/types";

const TYPE_KEYS: { value: QuestionType; label: MessageKey; help: MessageKey }[] = [
  { value: "INTRODUCTORY", label: "introductory", help: "introHelp" },
  { value: "BEHAVIOURAL", label: "behavioural", help: "behavHelp" },
  { value: "TECHNICAL", label: "technical", help: "techHelp" },
];

const SAMPLE_KEYS: Record<string, MessageKey> = {
  "TC-01": "sampleTc01",
  "TC-02": "sampleTc02",
  "TC-03": "sampleTc03",
  "TC-04": "sampleTc04",
  "TC-05": "sampleTc05",
  "TC-06": "sampleTc06",
};

export function SetupScreen() {
  const { state, actions } = useSession();
  const { t } = useLocale();
  const copy = useCopy();
  const resumeFile = useRef<HTMLInputElement>(null);
  const [openHelp, setOpenHelp] = useState<QuestionType | null>(null);

  return (
    <section className="sheet">
      <div className="sheet-bar"><LanguageSwitch /></div>
      <h1>{t("title")}</h1>
      <p className="lede">{t("lede")}</p>
      <form className="stack" onSubmit={(event) => { event.preventDefault(); void actions.submit(); }}>
        <label className="field-block">
          <span>{t("sample")}</span>
          <select className="field" value={state.presetId} onChange={(event) => actions.applyPreset(event.target.value)}>
            <option value="">{t("sampleBlank")}</option>
            {SAMPLE_CASES.map((item) => <option key={item.id} value={item.id}>{t(SAMPLE_KEYS[item.id])}</option>)}
          </select>
          <p className="help">{t("sampleHelp")}</p>
        </label>
        <label className="field-block">
          <span>{t("jobTitle")}</span>
          <input className="field" value={state.form.jobTitle} onChange={(event) => actions.setField("jobTitle", event.target.value)} />
          {state.errors.title && <small className="field-error">{copy(state.errors.title)}</small>}
        </label>
        <label className="field-block">
          <span>{t("company")}</span>
          <input className="field" value={state.form.company} onChange={(event) => actions.setField("company", event.target.value)} />
        </label>
        <div className="field-block">
          <label htmlFor="jd-text">{t("jobDescription")}</label>
          <textarea id="jd-text" className="field" value={state.form.jdText} onChange={(event) => actions.setField("jdText", event.target.value)} />
          {state.errors.jd && <small className="field-error">{copy(state.errors.jd)}</small>}
        </div>
        <div className="field-block">
          <label htmlFor="resume-text">{t("resume")}</label>
          <p className="help">{t("resumeHelp")}</p>
          <textarea id="resume-text" className="field" value={state.form.resumeText} onChange={(event) => actions.setField("resumeText", event.target.value)} />
          <div className="upload-row">
            <button type="button" className="btn btn-upload" onClick={() => resumeFile.current?.click()}>{t("upload")}</button>
            <span className="file-name">{state.resumeFileName ? copy(state.resumeFileName) : ""}</span>
            <input ref={resumeFile} className="visually-hidden" type="file" accept=".pdf,.doc,.docx,.txt,.md,.html,.htm,application/pdf,text/plain,text/html,text/markdown" onChange={(event) => { const file = event.target.files?.[0]; if (file) void actions.parseFile("resume", file); event.target.value = ""; }} />
          </div>
        </div>
        <label className="field-block">
          <span>{t("duration")}</span>
          <span className="upload-row">
            <input
              className="field field-minutes"
              type="number"
              inputMode="numeric"
              min={DURATION_MIN}
              max={DURATION_MAX}
              step={1}
              value={Number.isFinite(state.form.durationMinutes) ? state.form.durationMinutes : ""}
              onChange={(event) => {
                const raw = event.target.value;
                actions.setField("durationMinutes", raw === "" ? Number.NaN : Number(raw));
              }}
            />
            <span>{t("durationUnit")}</span>
          </span>
          {state.errors.duration && <small className="field-error">{copy(state.errors.duration)}</small>}
          <p className="help">{t("durationHelp")}</p>
        </label>
        <div className="field-block">
          <h2>{t("questionTypes")}</h2>
          <p className="help">{t("questionHelp")}</p>
          {TYPE_KEYS.map((type) => (
            <div key={type.value}>
              <div className="choice-line">
                <label className="choice">
                  <input type="checkbox" checked={state.typeOrder.includes(type.value)} onChange={(event) => actions.toggleType(type.value, event.target.checked)} />
                  <span className="box" aria-hidden="true" />
                  <span>{t(type.label)}</span>
                </label>
                <button type="button" className="info" aria-expanded={openHelp === type.value} onClick={() => setOpenHelp((current) => current === type.value ? null : type.value)}>
                  <span className="visually-hidden">{t("aboutType", { type: t(type.label) })}</span>
                  i
                </button>
              </div>
              {openHelp === type.value && <p className="info-text">{t(type.help)}</p>}
            </div>
          ))}
          {state.errors.types && <small className="field-error">{copy(state.errors.types)}</small>}
        </div>
        <fieldset className="field-block">
          <legend>{t("profile")}</legend>
          <div className="mode-row">
            <label className="choice">
              <input type="radio" name="profile" value="local" checked={state.form.textModel === "local"} disabled={!state.textAvailable.local || !state.b2Available.local} onChange={() => actions.setField("textModel", "local")} />
              <span className="dot" aria-hidden="true" />
              <span>{t("profileLocal")}</span>
            </label>
            <label className="choice">
              <input type="radio" name="profile" value="remote" checked={state.form.textModel === "remote"} disabled={!state.textAvailable.remote || !state.b2Available.remote} onChange={() => actions.setField("textModel", "remote")} />
              <span className="dot" aria-hidden="true" />
              <span>{t("profileRemote")}</span>
            </label>
          </div>
          <p className="help">{state.form.textModel === "local" ? t("profileLocalHelp") : state.b1Available ? t("profileRemoteHelp") : t("profileRemoteNoB1")}</p>
        </fieldset>
        <fieldset className="field-block">
          <legend>{t("speak")}</legend>
          <div className="mode-row">
            {(["B1", "B2"] as const).map((mode) => (
              <label className="choice" key={mode}>
                <input type="radio" name="speech" value={mode} checked={state.form.speechMode === mode} disabled={mode === "B1" && (state.form.textModel === "local" || !state.b1Available)} onChange={() => actions.setField("speechMode", mode)} />
                <span className="dot" aria-hidden="true" />
                <span>{mode === "B1" ? t("standard") : t("live")}</span>
              </label>
            ))}
          </div>
          <p className="help">{state.form.speechMode === "B2" ? t("liveHelp") : t("standardHelp")}</p>
        </fieldset>
        <div className="panel">
          <h2>{t("camera")} <span className="optional">{t("optional")}</span></h2>
          <p className="help">{t("cameraHelp")}</p>
          <div className="mode-row">
            <label className="choice">
              <input type="radio" name="camera" checked={state.form.cameraOn} onChange={() => actions.setField("cameraOn", true)} />
              <span className="box" aria-hidden="true" />
              <span>{t("on")}</span>
            </label>
            <label className="choice">
              <input type="radio" name="camera" checked={!state.form.cameraOn} onChange={() => actions.setField("cameraOn", false)} />
              <span className="box" aria-hidden="true" />
              <span>{t("off")}</span>
            </label>
          </div>
          <div className="panel-rule" />
          <label className="choice choice-plain">
            <input type="checkbox" checked={state.form.consent} disabled={!state.form.cameraOn} onChange={(event) => actions.setField("consent", event.target.checked)} />
            <span className="box" aria-hidden="true" />
            <span>{t("consent")}</span>
          </label>
          {state.errors.camera && <small className="field-error">{copy(state.errors.camera)}</small>}
        </div>
        <button className="btn btn-primary" type="submit" disabled={state.submitting}>{state.submitting ? t("saving") : t("continue")}</button>
      </form>
    </section>
  );
}
