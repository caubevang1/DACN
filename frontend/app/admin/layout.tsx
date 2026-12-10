import AdminGuard from "@/components/admin/AdminGuard";

/** Admins only; the navigation is the admin variant of the site header. */
export default function AdminLayout({ children }: LayoutProps<"/admin">) {
  return <AdminGuard>{children}</AdminGuard>;
}
