import type { Report } from "../../api/types";
import { useLocale } from "../../i18n/locale";
import type { MessageKey } from "../../i18n/messages";

const DIMENSIONS = ["answer_relevance", "answer_structure", "specific_examples"] as const;
const DIMENSION_KEY: Record<string, MessageKey> = {
  answer_relevance: "dimRelevance",
  answer_structure: "dimStructure",
  specific_examples: "dimExamples",
};

function shown(locale: string, english: string | undefined, chinese: string | null | undefined) {
  const zh = chinese?.trim();
  if (locale === "zh" && zh) return zh;
  return english || "";
}

function ring(score: number, max: number) {
  const radius = 36;
  const circumference = 2 * Math.PI * radius;
  const pct = max ? Math.max(0, Math.min(1, score / max)) : 0;
  return { circumference, dash: `${(circumference * pct).toFixed(2)} ${circumference.toFixed(2)}` };
}

export function ReportView({ report }: { report: Report }) {
  const { locale, t } = useLocale();
  const maxScore = report.maxScore || 10;
  const dimensions = (report.dimensions ?? []).filter((item) => DIMENSIONS.includes(item.key as (typeof DIMENSIONS)[number]));
  const moves = (report.moves ?? []).filter((item) => item.text).slice(0, 2);
  const reframe = (report.reframes ?? []).find(Boolean);
  const worked = report.workedWell && (report.workedWell.summary || report.workedWell.quote) ? report.workedWell : null;
  const scoreRing = typeof report.overallScore === "number" ? ring(report.overallScore, maxScore) : null;

  const score = (
    <article className="score-card">
      {scoreRing && (
        <div className="score-figure">
          <svg className="ring" viewBox="0 0 88 88" aria-hidden="true">
            <circle className="ring-track" cx="44" cy="44" r="36" />
            <circle className="ring-value" cx="44" cy="44" r="36" strokeDasharray={scoreRing.dash} transform="rotate(-90 44 44)" />
          </svg>
          <div className="score-caption">
            <p className="score-num">{report.overallScore?.toFixed(1)}</p>
            <p className="score-of">{t("outOf", { max: maxScore })}</p>
          </div>
        </div>
      )}
      <div>
        <h1 className="headline">{shown(locale, report.headline, report.headlineZh) || t("yourFeedback")}</h1>
        {shown(locale, report.summary, report.summaryZh) ? <p className="summary">{shown(locale, report.summary, report.summaryZh)}</p> : null}
      </div>
    </article>
  );

  const left = (
    <div className="review-col">
      {score}
      {shown(locale, report.cameraSummary, report.cameraSummaryZh) ? (
        <article className="plain-card">
          <h2>{t("onCamera")}</h2>
          <p className="summary">{shown(locale, report.cameraSummary, report.cameraSummaryZh)}</p>
        </article>
      ) : null}
      {moves.length > 0 && (
        <article className="plain-card">
          <h2>{t("moves")}</h2>
          <ol className="move-list">
            {moves.map((move, index) => (
              <li key={move.text} className="move">
                <span className="move-no">{index + 1}</span>
                <p>{shown(locale, move.text, move.textZh)}</p>
              </li>
            ))}
          </ol>
        </article>
      )}
    </div>
  );

  const dimensionsCard = dimensions.length > 0 && (
    <article className="plain-card">
      <h2>{t("where")}</h2>
      {dimensions.map((item) => {
        const value = typeof item.score === "number" ? item.score : 0;
        const label = DIMENSION_KEY[item.key] ? t(DIMENSION_KEY[item.key]) : item.label || item.key;
        return (
          <div className="dim" key={item.key}>
            <div className="dim-top">
              <span>{label}</span>
              <span>{value} / {maxScore}</span>
            </div>
            <div className="track" role="img" aria-label={t("scoreOf", { label, value, max: maxScore })}>
              <span style={{ width: `${(Math.max(0, Math.min(maxScore, value)) / maxScore) * 100}%` }} />
            </div>
            {shown(locale, item.reason, item.reasonZh) ? <p className="dim-reason">{shown(locale, item.reason, item.reasonZh)}</p> : null}
          </div>
        );
      })}
    </article>
  );

  return (
    <div className="review-stack">
      {dimensionsCard ? (
        <div className="review-grid">
          {left}
          <div className="review-col">{dimensionsCard}</div>
        </div>
      ) : (
        left
      )}
      {shown(locale, report.sectionRollup, report.sectionRollupZh) ? (
        <article className="plain-card">
          <h2>{t("across")}</h2>
          <p className="summary">{shown(locale, report.sectionRollup, report.sectionRollupZh)}</p>
        </article>
      ) : null}
      {reframe && (
        <article className="plain-card">
          <h2>{t("reframe")}</h2>
          {shown(locale, reframe.problem, reframe.problemZh) ? <p className="reframe-problem">{shown(locale, reframe.problem, reframe.problemZh)}</p> : null}
          <div className="pair">
            <div className="said-card">
              <p className="pair-label">{t("said")}</p>
              <p>{reframe.whatYouSaid ? `“${reframe.whatYouSaid}”` : ""}</p>
            </div>
            <div className="say-card">
              <p className="pair-label say-label">{t("say")}</p>
              <p>{reframe.sayItLikeThis ? `“${reframe.sayItLikeThis}”` : ""}</p>
              {locale === "zh" && reframe.sayItLikeThisZh?.trim() ? <p className="say-zh">{reframe.sayItLikeThisZh.trim()}</p> : null}
            </div>
          </div>
        </article>
      )}
      {worked && (
        <article className="plain-card">
          <h2>{t("worked")}</h2>
          {shown(locale, worked.summary, worked.summaryZh) ? <p className="summary">{shown(locale, worked.summary, worked.summaryZh)}</p> : null}
          {worked.quote && (
            <>
              <p className="pull-label">{t("fromAnswer")}</p>
              <blockquote className="pullquote">“{worked.quote}”</blockquote>
            </>
          )}
        </article>
      )}
    </div>
  );
}
