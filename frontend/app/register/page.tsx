import type { Metadata } from "next";
import RegisterForm from "@/components/auth/RegisterForm";

export const metadata: Metadata = { title: "Đăng ký · Music Box Hà Nội" };

export default function RegisterPage() {
  return (
    <main className="mx-auto flex w-full max-w-sm flex-1 flex-col gap-6 px-6 py-16">
      <div className="flex flex-col gap-2">
        <h1 className="text-2xl font-bold tracking-tight">Tạo tài khoản</h1>
        <p className="text-sm text-zinc-600 dark:text-zinc-400">
          Lưu quán yêu thích, đặt phòng và nhận thông báo khi giá thay đổi.
        </p>
      </div>
      <RegisterForm />
    </main>
  );
}
