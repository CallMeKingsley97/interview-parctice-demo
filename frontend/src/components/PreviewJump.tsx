import { previewPageFrom, type PreviewPage } from "../state/preview";
import { useSession } from "../state/session";
import { useLocale } from "../i18n/locale";

const PAGES: PreviewPage[] = ["setup", "check", "speaking", "listening", "thinking", "video", "review", "empty", "fail"];

const LABEL: Record<PreviewPage, { zh: string; en: string }> = {
  setup: { zh: "填写", en: "Setup" },
  check: { zh: "检查", en: "Check" },
  speaking: { zh: "面试 · 说", en: "Interview · speaking" },
  listening: { zh: "面试 · 听", en: "Interview · listening" },
  thinking: { zh: "面试 · 想", en: "Interview · thinking" },
  video: { zh: "面试 · 视频", en: "Interview · video" },
  review: { zh: "复盘", en: "Review" },
  empty: { zh: "复盘 · 无回答", en: "Review · empty" },
  fail: { zh: "复盘 · 失败", en: "Review · failed" },
};

export function PreviewJump() {
  const { state, actions } = useSession();
  const { locale } = useLocale();
  if (!import.meta.env.DEV) return null;
  const current = previewPageFrom(state.screen, state.reportStatus, state.aiState, state.serverCamera);
  const lang = locale === "zh" ? "zh" : "en";
  return (
    <label className="preview-jump">
      {lang === "zh" ? "看页面" : "Preview"}
      <select value={current} onChange={(event) => actions.showPreview(event.target.value as PreviewPage)}>
        {PAGES.map((page) => <option key={page} value={page}>{LABEL[page][lang]}</option>)}
      </select>
    </label>
  );
}
