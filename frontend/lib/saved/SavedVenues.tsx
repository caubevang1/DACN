"use client";

import { useRouter } from "next/navigation";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

type SavedContextValue = {
  /** ids of the venues the user saved; empty when signed out */
  ids: ReadonlySet<number>;
  /** false until the signed-in user's ids have arrived */
  ready: boolean;
  /** saves or unsaves; signed out, it sends the user to the login page first */
  toggle: (venueId: number, name?: string) => void;
};

const SavedContext = createContext<SavedContextValue | null>(null);

/**
 * The signed-in user's saved venues (the heart). Search results stay public and cacheable: the ids are loaded
 * once here and every heart reads them, so saving in one place updates them all.
 */
export function SavedVenuesProvider({ children }: { children: React.ReactNode }) {
  const { status, user, authRequest } = useAuth();
  const router = useRouter();
  const [loaded, setLoaded] = useState<{ userId: number; ids: Set<number> } | null>(null);
  const userId = user?.id ?? null;

  useEffect(() => {
    if (userId == null) return;
    let live = true;
    authRequest<number[]>("/me/saved/ids")
      .then((list) => live && setLoaded({ userId, ids: new Set(list) }))
      .catch(() => {});
    return () => {
      live = false;
    };
  }, [userId, authRequest]);

  const ids = useMemo(() => (loaded && loaded.userId === userId ? loaded.ids : new Set<number>()), [loaded, userId]);

  const toggle = useCallback(
    (venueId: number, name?: string) => {
      if (status !== "authenticated" || userId == null) {
        // read at click time: a URL hook here would make every page dynamic
        router.push(`/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`);
        return;
      }
      const wasSaved = ids.has(venueId);
      const flip = (saved: boolean) =>
        setLoaded((cur) => {
          const next = new Set(cur && cur.userId === userId ? cur.ids : []);
          if (saved) next.add(venueId);
          else next.delete(venueId);
          return { userId, ids: next };
        });
      flip(!wasSaved);
      authRequest<void>(`/me/saved/${venueId}`, { method: wasSaved ? "DELETE" : "PUT" })
        .then(() =>
          toast.success(
            wasSaved ? "Đã bỏ lưu" : `Đã lưu ${name ?? "quán"}`,
            wasSaved ? undefined : { action: { label: "Xem", onClick: () => router.push("/saved") } },
          ),
        )
        .catch((e: unknown) => {
          flip(wasSaved);
          toast.error(e instanceof ApiError ? e.message : "Không lưu được, vui lòng thử lại");
        });
    },
    [status, userId, ids, authRequest, router],
  );

  const ready = loaded != null && loaded.userId === userId;
  const value = useMemo(() => ({ ids, ready, toggle }), [ids, ready, toggle]);
  return <SavedContext.Provider value={value}>{children}</SavedContext.Provider>;
}

/** Whether one venue is saved, and the toggle for it. */
export function useSavedVenue(venueId: number, name?: string): { saved: boolean; toggle: () => void } {
  const ctx = useContext(SavedContext);
  if (!ctx) throw new Error("useSavedVenue phải dùng bên trong SavedVenuesProvider");
  return { saved: ctx.ids.has(venueId), toggle: () => ctx.toggle(venueId, name) };
}

/** The saved ids, or null until they have loaded (lists filter on them only once they are known). */
export function useSavedIds(): ReadonlySet<number> | null {
  const ctx = useContext(SavedContext);
  if (!ctx) throw new Error("useSavedIds phải dùng bên trong SavedVenuesProvider");
  return ctx.ready ? ctx.ids : null;
}
