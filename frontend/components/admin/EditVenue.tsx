"use client";

import { use, useEffect, useState } from "react";
import { AdminPage } from "@/components/admin/AdminPage";
import VenueEditor from "@/components/admin/VenueEditor";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { VenueEditView } from "@/lib/types/admin";
import { venueRecordStatus } from "@/lib/ui/status";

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

  const back = { href: "/admin/venues", label: "Quán" };
  if (result?.id !== id) {
    return (
      <AdminPage title="Sửa quán" back={back}>
        <Loading />
      </AdminPage>
    );
  }
  if (result.error || !result.venue) {
    return (
      <AdminPage title="Sửa quán" back={back}>
        <Notice tone="danger">{result.error}</Notice>
      </AdminPage>
    );
  }
  const venue = result.venue;
  return (
    <AdminPage
      title={
        <>
          {venue.name}
          <StatusBadge status={venueRecordStatus(venue.status)} />
        </>
      }
      description={venue.ownerEmail ? `Chủ quán: ${venue.ownerEmail}` : "Chưa có chủ quán"}
      back={back}
    >
      {/* key: rebuild the form when newer data arrives (e.g. saved in another tab) */}
      <VenueEditor key={`${venue.id}-${venue.dataVersion}`} venue={venue} />
    </AdminPage>
  );
}
