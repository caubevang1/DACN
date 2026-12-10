import { Suspense } from "react";
import OwnerGuard from "@/components/owner/OwnerGuard";
import OwnerVenueNav from "@/components/owner/OwnerVenueNav";

export default function OwnerVenueLayout({ children }: LayoutProps<"/owner/venues/[id]">) {
  return (
    <OwnerGuard>
      {/* usePathname needs Suspense so the shell can still prerender */}
      <Suspense fallback={<div className="h-24" />}>
        <OwnerVenueNav />
      </Suspense>
      <main className="mx-auto flex w-full max-w-[1440px] flex-1 flex-col gap-6 px-5 pt-5 pb-12 md:px-12">{children}</main>
    </OwnerGuard>
  );
}
