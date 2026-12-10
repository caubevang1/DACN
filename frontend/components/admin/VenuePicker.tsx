"use client";

import { useCallback } from "react";
import { VenueCombobox, type VenueOption } from "@/components/common/VenueCombobox";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AdminVenuePage, AdminVenueRow } from "@/lib/types/admin";

type Option = VenueOption & { row: AdminVenueRow };

const toOption = (row: AdminVenueRow): Option => ({ id: row.id, name: row.name, detail: row.address ?? row.ward ?? row.slug, row });

/** Search venues by name (accents optional) and pick one; merged venues are left out. */
export default function VenuePicker({
  value,
  onChange,
  disabled,
  id,
}: {
  value: AdminVenueRow | null;
  onChange: (v: AdminVenueRow | null) => void;
  disabled?: boolean;
  id?: string;
}) {
  const { authRequest } = useAuth();
  const search = useCallback(
    (q: string) =>
      authRequest<AdminVenuePage>(`/admin/venues?q=${encodeURIComponent(q)}&size=8`).then((page) =>
        page.items.filter((v) => v.status !== "MERGED").map(toOption),
      ),
    [authRequest],
  );
  return (
    <VenueCombobox<Option>
      id={id}
      value={value ? toOption(value) : null}
      onChange={(o) => onChange(o?.row ?? null)}
      search={search}
      disabled={disabled}
    />
  );
}
