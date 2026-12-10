import type { Metadata } from "next";
import VenuePageList from "@/components/admin/VenuePageList";

export const metadata: Metadata = { title: "Fanpage · Music Box Hà Nội" };

export default function AdminPagesPage() {
  return <VenuePageList />;
}
