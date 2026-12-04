import type { QuestionType } from "../../api/types";
import { cueDeck, groupPrompts, type CueKind, type CueLines } from "./cueCards";
import { useLocale } from "../../i18n/locale";
import type { MessageKey } from "../../i18n/messages";

const SECTION: { kind: CueKind; label: MessageKey; questionType: QuestionType }[] = [
  { kind: "behavioural", label: "behavioural", questionType: "BEHAVIOURAL" },
  { kind: "technical", label: "technical", questionType: "TECHNICAL" },
];

function CueText({ lines, answer }: { lines: CueLines; answer?: boolean }) {
  const enClass = answer ? "cue-answer-en" : "cue-en";
  const zhClass = answer ? "cue-answer-zh" : "cue-zh";
  return (
    <>
      <p className={enClass}>{lines.en}</p>
      <p className={zhClass}>{lines.zh}</p>
    </>
  );
}

export function CuePanel({ presetId, jobTitle, questionType }: {
  presetId: string;
  jobTitle: string;
  questionType: QuestionType | "";
}) {
  const { t } = useLocale();
  const deck = cueDeck(presetId, jobTitle);
  if (!deck) return null;
  const grouped = groupPrompts(deck.prompts);
  return (
    <aside className="cue-panel" aria-label={t("cueTitle")}>
      <h2>{t("cueTitle")}</h2>
      <p className="cue-note">{t("cueNote")}</p>
      {SECTION.map((section) => (
        <section key={section.kind} className={questionType === section.questionType ? "cue-section is-current" : "cue-section"}>
          <h3>{t(section.label)}</h3>
          <ol>
            {grouped[section.kind].map((item) => (
              <li key={item.en}>
                <CueText lines={item} />
                <div className="cue-answer">
                  <CueText lines={item.answer} answer />
                </div>
              </li>
            ))}
          </ol>
        </section>
      ))}
    </aside>
  );
}
