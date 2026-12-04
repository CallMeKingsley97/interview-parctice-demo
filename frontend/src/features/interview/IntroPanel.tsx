import { useLocale } from "../../i18n/locale";
import type { SpokenIntro } from "./selfIntro";

export function IntroPanel({ intro, current }: {
  intro: SpokenIntro;
  current: boolean;
}) {
  const { t } = useLocale();
  return (
    <aside className={current ? "intro-panel is-current" : "intro-panel"} aria-label={t("introTitle")}>
      <h2>{t("introTitle")}</h2>
      <p className="cue-note">{t(intro.fromResume === false ? "introRoleNote" : "introNote")}</p>
      <p className="intro-en">{intro.en}</p>
      <p className="intro-zh">{intro.zh}</p>
    </aside>
  );
}
