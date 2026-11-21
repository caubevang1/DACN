"use client";

import { useEffect, useState } from "react";
import type { Health } from "@/lib/types/health";

type State =
  | { kind: "loading" }
  | { kind: "ok"; health: Health }
  | { kind: "error"; message: string };

/** Ô trạng thái gọi /api/health, dùng để kiểm tra frontend nối được với backend. */
export default function ApiStatus() {
  const [state, setState] = useState<State>({ kind: "loading" });

  useEffect(() => {
    let cancelled = false;
    fetch("/api/health", { cache: "no-store" })
      .then(async (res) => {
        const body = (await res.json()) as Health;
        if (!cancelled) setState({ kind: "ok", health: body });
      })
      .catch(() => {
        if (!cancelled) setState({ kind: "error", message: "Không kết nối được API Server (cổng 8080)" });
      });
    return () => {
      cancelled = true;
    };
  }, []);

  if (state.kind === "loading") {
    return <p className="text-sm text-zinc-500">Đang kiểm tra API…</p>;
  }
  if (state.kind === "error") {
    return <StatusLine up={false} label={state.message} />;
  }

  const { health } = state;
  return (
    <div className="flex flex-col gap-1">
      <StatusLine up={health.status === "UP"} label={`API Server: ${health.status}`} />
      <StatusLine
        up={health.db.status === "UP"}
        label={
          health.db.status === "UP"
            ? `Cơ sở dữ liệu: UP (role ${health.db.user}, ${health.db.venues} quán)`
            : "Cơ sở dữ liệu: DOWN"
        }
      />
    </div>
  );
}

function StatusLine({ up, label }: { up: boolean; label: string }) {
  return (
    <p className="flex items-center gap-2 text-sm">
      <span className={`inline-block h-2.5 w-2.5 rounded-full ${up ? "bg-emerald-500" : "bg-red-500"}`} />
      {label}
    </p>
  );
}
