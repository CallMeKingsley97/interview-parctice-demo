import { PreviewJump } from "./components/PreviewJump";
import { useCopy, useLocale } from "./i18n/locale";
import { CheckScreen } from "./screens/CheckScreen/CheckScreen";
import { InterviewScreen } from "./screens/InterviewScreen/InterviewScreen";
import { ReviewScreen } from "./screens/ReviewScreen/ReviewScreen";
import { SetupScreen } from "./screens/SetupScreen/SetupScreen";
import { useSession } from "./state/session";

export function App() {
  const { state, actions } = useSession();
  const { t } = useLocale();
  const copy = useCopy();
  return (
    <>
      <a className="skip" href="#main">{t("skip")}</a>
      <PreviewJump />
      {state.banner && <div className="banner" role="status">{copy(state.banner)}</div>}
      {state.toast && (
        <div className="toast" role="alert">
          <p>{state.toast.startsWith("k:") ? copy(state.toast) : t("planFailDetail", { detail: state.toast })}</p>
          <button type="button" className="toast-close" aria-label={t("dismiss")} onClick={actions.clearToast}>×</button>
        </div>
      )}
      <main id="main" data-screen={state.screen}>
        {state.screen === "setup" && <SetupScreen />}
        {state.screen === "check" && <CheckScreen />}
        {state.screen === "interview" && <InterviewScreen />}
        {state.screen === "review" && <ReviewScreen />}
      </main>
    </>
  );
}
