import type { QuestionType } from "../../api/types";
import { cueDeck, type CueKind } from "./cueCards";
import { useLocale } from "../../i18n/locale";

const SECTION: { kind: CueKind; label: "behavioural" | "technical" }[] = [
  { kind: "behavioural", label: "behavioural" },
  { kind: "technical", label: "technical" },
];

export function CuePanel({ presetId, jobTitle, questionType }: {
  presetId: string;
  jobTitle: string;
  questionType: QuestionType | "";
}) {
  const { t } = useLocale();
  const deck = cueDeck(presetId, jobTitle);
  if (!deck) return null;
  const current: CueKind | "" = questionType === "BEHAVIOURAL" ? "behavioural" : questionType === "TECHNICAL" ? "technical" : "";
  return (
    <aside className="cue-panel" aria-label={t("cueTitle")}>
      <h2>{t("cueTitle")}</h2>
      <p className="cue-note">{t("cueNote")}</p>
      {SECTION.map((section) => (
        <section key={section.kind} className={current === section.kind ? "cue-section is-current" : "cue-section"}>
          <h3>{t(section.label)}</h3>
          <ol>
            {deck.prompts.filter((item) => item.kind === section.kind).map((item) => (
              <li key={item.en}>
                <p className="cue-en">{item.en}</p>
                <p className="cue-zh">{item.zh}</p>
              </li>
            ))}
          </ol>
        </section>
      ))}
    </aside>
  );
}
