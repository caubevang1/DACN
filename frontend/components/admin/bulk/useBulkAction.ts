"use client";

import { useCallback, useState } from "react";
import { toast } from "sonner";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

/** Server answer of every bulk endpoint: {@code label} null = name it from the rows on screen. */
type BulkResponse = { done: number; skipped: { id: number; label: string | null; reason: string }[] };

export type SkippedItem = { id: number; label: string; reason: string };
export type BulkReport = { done: number; doneText: string; skipped: SkippedItem[] };

type Options = {
  /** toast text for {@code n} items done */
  done: (n: number) => string;
  /** row names by id, for skipped items the server does not name */
  names?: ReadonlyMap<number, string>;
};

/**
 * Posts one bulk request at a time. Items done are a toast; items left as they were open a report with the reason
 * of each. {@code onSettled} runs after every answer (reload the list, clear the selection).
 */
export function useBulkAction(onSettled: () => void) {
  const { authRequest } = useAuth();
  const [pending, setPending] = useState<string | null>(null);
  const [report, setReport] = useState<BulkReport | null>(null);

  const run = useCallback(
    async (key: string, path: string, body: unknown, { done, names }: Options): Promise<boolean> => {
      setPending(key);
      try {
        const r = await authRequest<BulkResponse>(path, { method: "POST", body });
        const skipped = r.skipped.map((s) => ({ id: s.id, reason: s.reason, label: s.label ?? names?.get(s.id) ?? `#${s.id}` }));
        if (skipped.length > 0) setReport({ done: r.done, doneText: done(r.done), skipped });
        else if (r.done > 0) toast.success(done(r.done));
        else toast.info("Không có mục nào cần xử lý.");
        onSettled();
        return true;
      } catch (e) {
        toast.error(e instanceof ApiError ? e.message : "Thao tác thất bại");
        return false;
      } finally {
        setPending(null);
      }
    },
    [authRequest, onSettled],
  );

  return { pending, run, report, closeReport: useCallback(() => setReport(null), []) };
}
