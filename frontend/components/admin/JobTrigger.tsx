"use client";

import Link from "next/link";
import { useState } from "react";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

/** Button that enqueues a background job (geocoding, duplicate scan); results show up under Proposals. */
export default function JobTrigger({ path, label, done, className }: { path: string; label: string; done: string; className?: string }) {
  const { authRequest } = useAuth();
  const [state, setState] = useState<{ tone: "ok" | "error"; text: string } | null>(null);
  const [pending, setPending] = useState(false);

  async function run() {
    setPending(true);
    setState(null);
    try {
      await authRequest(path, { method: "POST" });
      setState({ tone: "ok", text: done });
    } catch (e) {
      setState({ tone: "error", text: e instanceof ApiError ? e.message : "Không tạo được tác vụ" });
    } finally {
      setPending(false);
    }
  }

  return (
    <span className={`inline-flex flex-wrap items-center gap-2 text-sm ${className ?? ""}`}>
      <button
        type="button"
        onClick={run}
        disabled={pending}
        className="rounded-lg border border-zinc-300 px-4 py-2 font-medium hover:bg-zinc-100 disabled:opacity-60 dark:border-zinc-700 dark:hover:bg-zinc-800"
      >
        {pending ? "Đang gửi…" : label}
      </button>
      {state && (
        <span role="status" className={state.tone === "error" ? "text-red-600" : "text-emerald-700 dark:text-emerald-400"}>
          {state.text}
          {state.tone === "ok" && (
            <Link href="/admin/proposals" className="ml-1 underline">
              Xem đề xuất
            </Link>
          )}
        </span>
      )}
    </span>
  );
}
