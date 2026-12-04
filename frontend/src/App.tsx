import { PreviewJump } from "./components/PreviewJump";
import { useCopy, useLocale } from "./i18n/locale";
import { CheckScreen } from "./screens/CheckScreen/CheckScreen";
import { InterviewScreen } from "./screens/InterviewScreen/InterviewScreen";
import { ReviewScreen } from "./screens/ReviewScreen/ReviewScreen";
import { SetupScreen } from "./screens/SetupScreen/SetupScreen";
import { useSession } from "./state/session";

export function App() {
  const { state } = useSession();
  const { t } = useLocale();
  const copy = useCopy();
  return (
    <>
      <a className="skip" href="#main">{t("skip")}</a>
      <PreviewJump />
      {state.banner && <div className="banner" role="status">{copy(state.banner)}</div>}
      <main id="main" data-screen={state.screen}>
        {state.screen === "setup" && <SetupScreen />}
        {state.screen === "check" && <CheckScreen />}
        {state.screen === "interview" && <InterviewScreen />}
        {state.screen === "review" && <ReviewScreen />}
      </main>
    </>
  );
}
