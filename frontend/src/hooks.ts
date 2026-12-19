import { useCallback, useEffect, useState } from "react";
import { ApiError } from "./api";

/** Loads data on mount (and when deps change); returns [data, error, reload]. */
export function useLoad<T>(loader: () => Promise<T>, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const load = useCallback(loader, deps);
  const reload = useCallback(() => {
    load().then((d) => { setData(d); setError(null); })
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : String(e)));
  }, [load]);
  useEffect(() => { reload(); }, [reload]);
  return [data, error, reload, setData] as const;
}
