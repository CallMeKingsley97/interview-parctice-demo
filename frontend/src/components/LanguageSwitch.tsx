import { useLocale } from "../i18n/locale";

export function LanguageSwitch() {
  const { locale, setLocale, t } = useLocale();
  return (
    <div className="lang" role="group" aria-label={t("language")}>
      <button type="button" aria-pressed={locale === "en"} onClick={() => setLocale("en")}>English</button>
      <button type="button" aria-pressed={locale === "zh"} onClick={() => setLocale("zh")}>中文</button>
    </div>
  );
}
