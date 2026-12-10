"use client";

import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { ProposalPage } from "@/lib/types/pipeline";

export type Neighbors = { prev: number | null; next: number | null };

/**
 * The pending proposals before and after this one, in queue order (highest confidence first), for J/K
 * and for moving on after a decision. Looks at the first 100 pending proposals.
 */
export function useProposalNeighbors(id: number): Neighbors {
  const { authRequest } = useAuth();
  const [ids, setIds] = useState<number[]>([]);

  useEffect(() => {
    let cancelled = false;
    authRequest<ProposalPage>("/admin/proposals?status=PENDING&sort=confidence&size=100")
      .then((p) => !cancelled && setIds(p.items.map((r) => r.id)))
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [authRequest]);

  const at = ids.indexOf(id);
  if (at < 0) return { prev: null, next: ids.find((x) => x !== id) ?? null };
  return { prev: at > 0 ? ids[at - 1] : null, next: at + 1 < ids.length ? ids[at + 1] : null };
}
