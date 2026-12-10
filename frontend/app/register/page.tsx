import type { Metadata } from "next";
import Link from "next/link";
import AuthLayout from "@/components/auth/AuthLayout";
import RegisterForm from "@/components/auth/RegisterForm";

export const metadata: Metadata = { title: "Đăng ký · Music Box Hà Nội" };

export default function RegisterPage() {
  return (
    <AuthLayout
      title="Tạo tài khoản"
      closeHref="/login"
      footer={
        <p className="text-center text-sm text-text-secondary">
          Đã có tài khoản?{" "}
          <Link href="/login" className="font-semibold text-foreground underline underline-offset-2">
            Đăng nhập
          </Link>
        </p>
      }
    >
      <RegisterForm />
    </AuthLayout>
  );
}
