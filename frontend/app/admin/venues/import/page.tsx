import { redirect } from "next/navigation";

/** The import is a dialog on the venue list now; old links open it there. */
export default function AdminVenueImportPage() {
  redirect("/admin/venues?import=1");
}
