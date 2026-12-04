import { useEffect, useLayoutEffect, useRef, useState, type PointerEvent as ReactPointerEvent } from "react";
import { uploadSnapshot } from "../../api/endpoints";

const SNAPSHOT_MINUTES = [5, 10, 15];
const FRAME_W = 196;
const FRAME_H = 132;

type Box = { x: number; y: number; w: number; h: number };

function clampBox(box: Box): Box {
  const margin = 8;
  return {
    x: Math.min(Math.max(margin, box.x), Math.max(margin, window.innerWidth - FRAME_W - margin)),
    y: Math.min(Math.max(margin, box.y), Math.max(margin, window.innerHeight - FRAME_H - margin)),
    w: FRAME_W,
    h: FRAME_H,
  };
}

function defaultBox(): Box {
  return clampBox({
    x: window.innerWidth - FRAME_W - 28,
    y: window.innerHeight - FRAME_H - 108,
    w: FRAME_W,
    h: FRAME_H,
  });
}

export function useCamera(sessionId: string | null, startedAt: number | null, ending: boolean) {
  const videoRef = useRef<HTMLVideoElement>(null);
  const frameRef = useRef<HTMLDivElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const box = useRef<Box | null>(null);
  const generation = useRef(0);
  const [live, setLive] = useState(false);
  const [full, setFull] = useState(false);
  const sent = useRef(new Set<number>());
  const tries = useRef<Record<number, number>>({});
  const busy = useRef(false);
  const startedRef = useRef(startedAt);
  startedRef.current = startedAt;

  function paint(next: Box) {
    box.current = next;
    const node = frameRef.current;
    if (!node || document.fullscreenElement === node) return;
    node.style.left = `${next.x}px`;
    node.style.top = `${next.y}px`;
    node.style.width = `${next.w}px`;
    node.style.height = `${next.h}px`;
    node.style.right = "auto";
    node.style.bottom = "auto";
  }

  const paintRef = useRef(paint);
  paintRef.current = paint;

  useEffect(() => {
    const onChange = () => {
      const node = frameRef.current;
      const active = document.fullscreenElement === node;
      setFull(active);
      if (!node) return;
      if (active) {
        node.style.left = "";
        node.style.top = "";
        node.style.width = "";
        node.style.height = "";
        node.style.right = "";
        node.style.bottom = "";
        return;
      }
      paintRef.current(clampBox(box.current ?? defaultBox()));
    };
    document.addEventListener("fullscreenchange", onChange);
    return () => document.removeEventListener("fullscreenchange", onChange);
  }, []);

  useEffect(() => {
    const onResize = () => {
      if (!box.current || document.fullscreenElement === frameRef.current) return;
      paintRef.current(clampBox(box.current));
    };
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, []);

  useLayoutEffect(() => {
    if (!live) return;
    paint(clampBox(box.current ?? defaultBox()));
  }, [live]);

  useEffect(() => {
    const video = videoRef.current;
    if (!live || !video) return;
    video.srcObject = streamRef.current;
    return () => {
      video.srcObject = null;
    };
  }, [live]);

  function markReached() {
    if (startedRef.current == null) return;
    const elapsed = (Date.now() - startedRef.current) / 60000;
    SNAPSHOT_MINUTES.forEach((minute) => {
      if (elapsed >= minute) sent.current.add(minute);
    });
  }

  async function start() {
    if (streamRef.current) {
      setLive(true);
      return;
    }
    const ticket = generation.current + 1;
    generation.current = ticket;
    const stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: "user", width: { ideal: 640 }, height: { ideal: 480 } },
      audio: false,
    });
    if (ticket !== generation.current) {
      stream.getTracks().forEach((track) => track.stop());
      return;
    }
    streamRef.current = stream;
    setLive(true);
  }

  function stop() {
    generation.current += 1;
    markReached();
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    if (videoRef.current) videoRef.current.srcObject = null;
    setLive(false);
    if (document.fullscreenElement === frameRef.current) document.exitFullscreen().catch(() => undefined);
  }

  useEffect(() => () => {
    generation.current += 1;
    streamRef.current?.getTracks().forEach((track) => track.stop());
  }, []);

  function toggleFull() {
    const frame = frameRef.current;
    if (!frame) return;
    if (document.fullscreenElement === frame) document.exitFullscreen().catch(() => undefined);
    else frame.requestFullscreen().catch(() => undefined);
  }

  function beginDrag(event: ReactPointerEvent<HTMLDivElement>) {
    if (event.button !== 0) return;
    if ((event.target as HTMLElement).closest("button")) return;
    if (document.fullscreenElement === frameRef.current) return;
    const node = event.currentTarget;
    const origin = { ...(box.current ?? defaultBox()) };
    const startX = event.clientX;
    const startY = event.clientY;
    node.setPointerCapture(event.pointerId);
    const move = (ev: PointerEvent) => {
      paintRef.current(clampBox({
        ...origin,
        x: origin.x + ev.clientX - startX,
        y: origin.y + ev.clientY - startY,
      }));
    };
    const end = (ev: PointerEvent) => {
      node.removeEventListener("pointermove", move);
      node.removeEventListener("pointerup", end);
      node.removeEventListener("pointercancel", end);
      if (node.hasPointerCapture(ev.pointerId)) node.releasePointerCapture(ev.pointerId);
    };
    node.addEventListener("pointermove", move);
    node.addEventListener("pointerup", end);
    node.addEventListener("pointercancel", end);
  }

  useEffect(() => {
    if (!live || startedAt == null || !sessionId) return;
    const timer = window.setInterval(() => {
      if (busy.current || ending) return;
      const elapsed = (Date.now() - startedAt) / 60000;
      const video = videoRef.current;
      SNAPSHOT_MINUTES.forEach((minute) => {
        if (sent.current.has(minute)) return;
        const missed = elapsed >= minute + 0.35;
        const closed = elapsed >= minute && !live;
        if (missed || closed || ending) sent.current.add(minute);
      });
      const due = SNAPSHOT_MINUTES.find((minute) => !sent.current.has(minute) && elapsed >= minute && elapsed < minute + 0.35);
      if (due == null || !video?.videoWidth) return;
      busy.current = true;
      const canvas = document.createElement("canvas");
      canvas.width = video.videoWidth;
      canvas.height = video.videoHeight;
      canvas.getContext("2d")?.drawImage(video, 0, 0);
      canvas.toBlob((blob) => {
        if (!blob) {
          busy.current = false;
          return;
        }
        uploadSnapshot(sessionId, due, blob)
          .then(() => sent.current.add(due))
          .catch(() => {
            tries.current[due] = (tries.current[due] || 0) + 1;
            if (tries.current[due] >= 3) sent.current.add(due);
          })
          .finally(() => {
            busy.current = false;
          });
      }, "image/jpeg", 0.85);
    }, 1000);
    return () => window.clearInterval(timer);
  }, [live, startedAt, sessionId, ending]);

  return { videoRef, frameRef, live, full, start, stop, toggleFull, beginDrag };
}
