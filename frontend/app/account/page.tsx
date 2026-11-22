import type { Metadata } from "next";
import AccountPanel from "@/components/auth/AccountPanel";

export const metadata: Metadata = { title: "Tài khoản · Music Box Hà Nội" };

export default function AccountPage() {
  return (
    <main className="mx-auto flex w-full max-w-xl flex-1 flex-col gap-6 px-6 py-12">
      <h1 className="text-2xl font-bold tracking-tight">Tài khoản của tôi</h1>
      <AccountPanel />
    </main>
  );
}
