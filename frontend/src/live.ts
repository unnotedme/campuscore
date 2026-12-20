import { useEffect } from "react";
import { tokenStore } from "./api";

/**
 * LIVE-01: one WebSocket per tab. The server pushes {type: "notification" | "message", ...}; listeners
 * get them as "cc-live" window events. Reconnects with back-off; falls back silently to polling.
 */
export interface LiveMessage { type: string; [k: string]: unknown }

export function useLiveSocket(enabled: boolean) {
  useEffect(() => {
    if (!enabled) return;
    let ws: WebSocket | null = null;
    let retry = 1000;
    let timer: number | undefined;
    let stopped = false;
    const connect = () => {
      const token = tokenStore.get();
      if (!token || stopped) return;
      const proto = location.protocol === "https:" ? "wss" : "ws";
      ws = new WebSocket(`${proto}://${location.host}/ws?token=${encodeURIComponent(token)}`);
      ws.onopen = () => { retry = 1000; };
      ws.onmessage = (e) => {
        try { window.dispatchEvent(new CustomEvent<LiveMessage>("cc-live", { detail: JSON.parse(e.data) })); } catch { /* ignore */ }
      };
      ws.onclose = () => { if (!stopped) { timer = window.setTimeout(connect, retry); retry = Math.min(retry * 2, 30_000); } };
    };
    connect();
    return () => { stopped = true; clearTimeout(timer); ws?.close(); };
  }, [enabled]);
}

export function useLive(handler: (m: LiveMessage) => void) {
  useEffect(() => {
    const on = (e: Event) => handler((e as CustomEvent<LiveMessage>).detail);
    window.addEventListener("cc-live", on);
    return () => window.removeEventListener("cc-live", on);
  }, [handler]);
}
