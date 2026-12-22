import { useEffect, useState } from "react";
import { tokenStore } from "../api";

/** Object URLs for pictures already fetched, keyed by user and version, so every avatar on the page shares one download. */
const cache = new Map<string, Promise<string | null>>();

function load(userId: number, version: string): Promise<string | null> {
  const key = `${userId}@${version}`;
  let p = cache.get(key);
  if (!p) {
    // <img src> cannot send the bearer token, so fetch the bytes and show them from a blob URL.
    p = fetch(`/api/auth/users/${userId}/avatar?v=${encodeURIComponent(version)}`, { headers: { Authorization: `Bearer ${tokenStore.get()}` } })
      .then((r) => (r.ok ? r.blob() : null))
      .then((b) => (b ? URL.createObjectURL(b) : null))
      .catch(() => null);
    cache.set(key, p);
  }
  return p;
}

export const initials = (name: string) =>
  name.replace(/^Dr\.\s*/, "").split(/\s+/).map((p) => p[0]).slice(0, 2).join("").toUpperCase();

/**
 * PRF-01: the user's picture, or their initials when there is none (or while it loads).
 * Decorative by default: the name is always written next to it, so screen readers skip it.
 */
export function Avatar({ userId, name, version, size = 34, alt }: { userId: number; name: string; version?: string; size?: number; alt?: string }) {
  const [src, setSrc] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    setSrc(null);
    if (version) load(userId, version).then((u) => live && setSrc(u));
    return () => { live = false; };
  }, [userId, version]);
  const style = { width: size, height: size, fontSize: Math.round(size * 0.38) };
  return src
    ? <img className="avatar" src={src} alt={alt ?? ""} width={size} height={size} style={style} aria-hidden={alt ? undefined : true} />
    : <span className="avatar" style={style} aria-hidden={alt ? undefined : true} role={alt ? "img" : undefined} aria-label={alt}>{initials(name)}</span>;
}
