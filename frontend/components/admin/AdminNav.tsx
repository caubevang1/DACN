"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useAuth } from "@/lib/auth/AuthProvider";

const LINKS = [
  { href: "/admin/venues", label: "Quán" },
  { href: "/admin/sources", label: "Nguồn" },
  { href: "/admin/pages", label: "Fanpage" },
  { href: "/admin/proposals", label: "Đề xuất" },
  { href: "/admin/claims", label: "Nhận quán" },
  { href: "/admin/removals", label: "Yêu cầu gỡ" },
  { href: "/admin/jobs", label: "Tác vụ" },
];

/** Admin section navigation (admins only). */
export default function AdminNav() {
  const { user } = useAuth();
  const pathname = usePathname();
  if (user?.role !== "ADMIN") return null;
  return (
    <nav aria-label="Quản trị" className="border-b border-zinc-200 bg-zinc-50 dark:border-zinc-800 dark:bg-zinc-900/50">
      <ul className="mx-auto flex w-full max-w-6xl gap-1 overflow-x-auto px-4 text-sm lg:px-6">
        {LINKS.map((l) => {
          const active = pathname === l.href || pathname.startsWith(l.href + "/");
          return (
            <li key={l.href}>
              <Link
                href={l.href}
                aria-current={active ? "page" : undefined}
                className={`block border-b-2 px-3 py-2.5 ${
                  active
                    ? "border-zinc-900 font-semibold dark:border-zinc-100"
                    : "border-transparent text-zinc-500 hover:text-zinc-900 dark:hover:text-zinc-100"
                }`}
              >
                {l.label}
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
