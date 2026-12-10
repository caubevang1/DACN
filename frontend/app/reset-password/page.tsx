import type { Metadata } from "next";
import { Suspense } from "react";
import AuthLayout from "@/components/auth/AuthLayout";
import ResetPasswordForm from "@/components/auth/ResetPasswordForm";
import { Loading } from "@/components/common/Loading";

export const metadata: Metadata = { title: "Đặt lại mật khẩu · Music Box Hà Nội", robots: { index: false } };

export default function ResetPasswordPage() {
  return (
    <AuthLayout title="Đặt lại mật khẩu" closeHref="/login" heading="Chọn mật khẩu mới">
      {/* the token is in the link's query */}
      <Suspense fallback={<Loading />}>
        <ResetPasswordForm />
      </Suspense>
    </AuthLayout>
  );
}
