import { useId } from "react";
import { useLocale } from "../i18n/locale";
import type { MessageKey } from "../i18n/messages";

const STATE_KEY: Record<string, MessageKey> = {
  SPEAKING: "speaking",
  LISTENING: "listening",
  THINKING: "thinking",
  ENDING: "ending",
};

const PERIOD = 200;

function wavePath(base: number, amp: number, phase: number) {
  const left = -80;
  const right = 480;
  let d = "";
  for (let x = left; x <= right; x += 4) {
    const y = base + Math.sin(((x + phase) / PERIOD) * Math.PI * 2) * amp;
    d += `${d ? "L" : "M"}${x} ${y.toFixed(2)}`;
  }
  return `${d}L${right} 480L${left} 480Z`;
}

const BANDS = [
  { name: "foam", d: wavePath(34, 17, -18), y1: 16, y2: 72, stops: ["#FFF8EA", "#FEF0C8", "#FEE6B0"] },
  { name: "wash", d: wavePath(54, 14, 40), y1: 38, y2: 102, stops: ["#FEE6B0", "#FEDC94", "#FED48A"] },
  { name: "honey", d: wavePath(74, 12, 4), y1: 60, y2: 168, stops: ["#FEDC94", "#FED581", "#FCD178"] },
] as const;

export function Orb({ state }: { state: string }) {
  const { t } = useLocale();
  const visual = state === "SPEAKING" ? "speaking" : state === "LISTENING" ? "listening" : state === "THINKING" ? "thinking" : state === "ENDING" ? "ending" : "idle";
  const label = STATE_KEY[state] ? t(STATE_KEY[state]) : "";
  const uid = useId().replace(/:/g, "");

  return (
    <div className="orb" data-state={visual}>
      <div className="orb-disc">
        <div className="orb-tide">
          {BANDS.map((band) => {
            const gradId = `orb${band.name}${uid}`;
            return (
              <div key={band.name} className={`orb-drift orb-drift-${band.name}`}>
                <div className="orb-lap">
                  <svg className="orb-band" viewBox="0 0 400 460" preserveAspectRatio="none" aria-hidden="true">
                    <defs>
                      <linearGradient id={gradId} gradientUnits="userSpaceOnUse" x1="0" y1={band.y1} x2="0" y2={band.y2}>
                        <stop offset="0%" stopColor={band.stops[0]} />
                        <stop offset="42%" stopColor={band.stops[1]} />
                        <stop offset="100%" stopColor={band.stops[2]} />
                      </linearGradient>
                      <filter id={`soft${gradId}`} x="-8%" y="-30%" width="116%" height="160%">
                        <feGaussianBlur stdDeviation="2.2" />
                      </filter>
                    </defs>
                    <path d={band.d} fill={`url(#${gradId})`} filter={`url(#soft${gradId})`} />
                  </svg>
                </div>
              </div>
            );
          })}
        </div>
        <div className="orb-sheen" aria-hidden="true"><span /></div>
      </div>
      <p className="visually-hidden">{label}</p>
    </div>
  );
}
