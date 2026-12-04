import { LanguageSwitch } from "../../components/LanguageSwitch";
import { ReportView } from "../../features/review/ReportView";
import { useCopy, useLocale } from "../../i18n/locale";
import { useSession } from "../../state/session";

export function ReviewScreen() {
  const { state, actions } = useSession();
  const { t } = useLocale();
  const copy = useCopy();
  const role = state.form.company.trim()
    ? t("roleAt", { title: state.form.jobTitle.trim(), company: state.form.company.trim() })
    : state.form.jobTitle.trim();
  const mode = state.speechModeReason === "fallback" ? t("switched") : state.speechMode === "B2" ? t("liveVoice") : t("standardVoice");
  const pending = state.reportStatus === "GENERATING" || state.reportStatus === "NONE" || state.reportStatus === "";

  return (
    <section className="review-sheet">
      <div className="sheet-bar"><LanguageSwitch /></div>
      <div className="review-top">
        <p className="role-line">{role}</p>
        <p className="meta-line">{mode}</p>
      </div>
      {pending && <h1>{t("preparing")}</h1>}
      {state.reportStatus === "EMPTY" && (
        <div className="stack">
          <h1>{t("emptyTitle")}</h1>
          <p className="lede">{t("emptyBody")}</p>
          <button type="button" className="btn btn-primary" onClick={actions.practiceAnother}>{t("practice")}</button>
        </div>
      )}
      {state.reportStatus === "FAILED" && (
        <div className="stack">
          <h1>{t("reportFail")}</h1>
          <p className="lede">{state.reportError ? copy(state.reportError) : t("reportFail")}</p>
          <button type="button" className="btn btn-primary" onClick={actions.practiceAnother}>{t("practice")}</button>
        </div>
      )}
      {state.reportStatus === "READY" && state.report && (
        <>
          <ReportView report={state.report} />
          <button type="button" className="btn btn-quiet review-again" onClick={actions.practiceAnother}>{t("practice")}</button>
        </>
      )}
    </section>
  );
}
