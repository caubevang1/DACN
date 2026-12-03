import { Suspense } from "react";
import OwnerGuard from "@/components/owner/OwnerGuard";
import OwnerVenueNav from "@/components/owner/OwnerVenueNav";

export default function OwnerVenueLayout({ children }: LayoutProps<"/owner/venues/[id]">) {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      {/* usePathname needs Suspense so the shell can still prerender */}
      <Suspense fallback={<div className="h-8" />}>
        <OwnerVenueNav />
      </Suspense>
      <OwnerGuard>{children}</OwnerGuard>
    </main>
  );
}
