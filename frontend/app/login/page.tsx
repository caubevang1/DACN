import type { Metadata } from "next";
import AuthLayout from "@/components/auth/AuthLayout";
import LoginForm from "@/components/auth/LoginForm";

export const metadata: Metadata = { title: "Đăng nhập · Music Box Hà Nội" };

export default function LoginPage() {
  return (
    <AuthLayout title="Đăng nhập hoặc đăng ký" heading="Chào mừng đến Music Box Hà Nội">
      <LoginForm />
    </AuthLayout>
  );
}
