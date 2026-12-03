"use client";

import { use, useEffect, useState } from "react";
import VenueEditor from "@/components/admin/VenueEditor";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { VenueEditView } from "@/lib/types/admin";

type Result = { id: string; venue?: VenueEditView; error?: string };

/** Loads a venue by id and shows the edit form. */
export default function EditVenue({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [result, setResult] = useState<Result | null>(null);

  useEffect(() => {
    let cancelled = false;
    authRequest<VenueEditView>(`/admin/venues/${encodeURIComponent(id)}`)
      .then((venue) => !cancelled && setResult({ id, venue }))
      .catch((e: unknown) => !cancelled && setResult({ id, error: e instanceof ApiError ? e.message : "Không tải được quán" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id]);

  if (result?.id !== id) return <p className="text-sm text-zinc-500">Đang tải…</p>;
  if (result.error || !result.venue) return <p role="alert" className="text-sm text-red-600">{result.error}</p>;
  return (
    <>
      <h1 className="text-2xl font-bold tracking-tight">{result.venue.name}</h1>
      {result.venue.ownerEmail && <p className="-mt-4 text-sm text-zinc-500">Chủ quán: {result.venue.ownerEmail}</p>}
      {/* key: rebuild the form when newer data arrives (e.g. saved in another tab) */}
      <VenueEditor key={`${result.venue.id}-${result.venue.dataVersion}`} venue={result.venue} />
    </>
  );
}
