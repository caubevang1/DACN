import type { Metadata } from "next";
import AuthLayout from "@/components/auth/AuthLayout";
import ForgotPasswordForm from "@/components/auth/ForgotPasswordForm";

export const metadata: Metadata = { title: "Quên mật khẩu · Music Box Hà Nội" };

export default function ForgotPasswordPage() {
  return (
    <AuthLayout
      title="Quên mật khẩu"
      closeHref="/login"
      heading="Đặt lại mật khẩu"
      description="Nhập email bạn dùng để đăng ký, chúng tôi sẽ gửi liên kết đặt lại mật khẩu."
    >
      <ForgotPasswordForm />
    </AuthLayout>
  );
}
