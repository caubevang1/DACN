import { Suspense } from "react";
import AdminNav from "@/components/admin/AdminNav";

export default function AdminLayout({ children }: LayoutProps<"/admin">) {
  return (
    <>
      {/* usePathname cần Suspense để các trang có tham số động vẫn dựng sẵn được khung */}
      <Suspense fallback={<div className="h-10 border-b border-zinc-200 dark:border-zinc-800" />}>
        <AdminNav />
      </Suspense>
      {children}
    </>
  );
}
