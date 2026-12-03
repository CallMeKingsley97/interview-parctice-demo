import { useEffect, useRef, useState } from "react";
import { uploadSnapshot } from "../../api/endpoints";

const SNAPSHOT_MINUTES = [5, 10, 15];

export function useCamera(sessionId: string | null, startedAt: number | null, ending: boolean) {
  const videoRef = useRef<HTMLVideoElement>(null);
  const pipRef = useRef<HTMLButtonElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [live, setLive] = useState(false);
  const [full, setFull] = useState(false);
  const sent = useRef(new Set<number>());
  const tries = useRef<Record<number, number>>({});
  const busy = useRef(false);
  const startedRef = useRef(startedAt);
  startedRef.current = startedAt;

  useEffect(() => {
    const onChange = () => setFull(document.fullscreenElement === pipRef.current);
    document.addEventListener("fullscreenchange", onChange);
    return () => document.removeEventListener("fullscreenchange", onChange);
  }, []);

  function markReached() {
    if (startedRef.current == null) return;
    const elapsed = (Date.now() - startedRef.current) / 60000;
    SNAPSHOT_MINUTES.forEach((minute) => {
      if (elapsed >= minute) sent.current.add(minute);
    });
  }

  async function start() {
    const stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: "user", width: { ideal: 640 }, height: { ideal: 480 } },
      audio: false,
    });
    streamRef.current = stream;
    if (videoRef.current) videoRef.current.srcObject = stream;
    setLive(true);
  }

  function stop() {
    markReached();
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    if (videoRef.current) videoRef.current.srcObject = null;
    setLive(false);
    if (document.fullscreenElement === pipRef.current) document.exitFullscreen().catch(() => undefined);
  }

  useEffect(() => () => {
    streamRef.current?.getTracks().forEach((track) => track.stop());
  }, []);

  function toggleFull() {
    const pip = pipRef.current;
    if (!pip) return;
    if (document.fullscreenElement === pip) document.exitFullscreen().catch(() => undefined);
    else pip.requestFullscreen().catch(() => undefined);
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

  return { videoRef, pipRef, live, full, start, stop, toggleFull };
}
