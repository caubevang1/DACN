import type { Metadata } from "next";
import { AdminPage } from "@/components/admin/AdminPage";
import VenueEditor from "@/components/admin/VenueEditor";

export const metadata: Metadata = { title: "Thêm quán · Music Box Hà Nội" };

export default function NewVenuePage() {
  return (
    <AdminPage title="Thêm quán" back={{ href: "/admin/venues", label: "Quán" }}>
      <VenueEditor />
    </AdminPage>
  );
}
