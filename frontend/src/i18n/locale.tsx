import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { en, zh, type MessageKey } from "./messages";

export type Locale = "en" | "zh";

const STORAGE = "interview-locale";

function storedLocale(): Locale {
  try {
    const saved = localStorage.getItem(STORAGE);
    if (saved === "en" || saved === "zh") return saved;
  } catch {
    /* The page still works if storage is blocked. */
  }
  return navigator.language.toLowerCase().startsWith("zh") ? "zh" : "en";
}

type LocaleValue = {
  locale: Locale;
  setLocale: (locale: Locale) => void;
  t: (key: MessageKey, vars?: Record<string, string | number>) => string;
};

const LocaleContext = createContext<LocaleValue | null>(null);

function fill(template: string, vars?: Record<string, string | number>) {
  if (!vars) return template;
  return template.replace(/\{(\w+)\}/g, (_, name: string) => String(vars[name] ?? ""));
}

export function LocaleProvider({ children }: { children: ReactNode }) {
  const [locale, setLocaleState] = useState<Locale>(storedLocale);

  useEffect(() => {
    document.documentElement.lang = locale === "zh" ? "zh-CN" : "en";
    document.title = locale === "zh" ? zh.title : en.title;
    try {
      localStorage.setItem(STORAGE, locale);
    } catch {
      /* Ignore private-mode storage failures. */
    }
  }, [locale]);

  const value = useMemo<LocaleValue>(() => {
    const table = locale === "zh" ? zh : en;
    return {
      locale,
      setLocale: setLocaleState,
      t: (key, vars) => fill(table[key], vars),
    };
  }, [locale]);

  return <LocaleContext.Provider value={value}>{children}</LocaleContext.Provider>;
}

export function useLocale() {
  const value = useContext(LocaleContext);
  if (!value) throw new Error("Locale missing");
  return value;
}

export function useCopy() {
  const { t } = useLocale();
  return (value: string) => (value.startsWith("k:") ? t(value.slice(2) as MessageKey) : value);
}
