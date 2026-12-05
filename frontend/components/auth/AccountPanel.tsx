"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import NotificationSettings from "@/components/account/NotificationSettings";
import FormField, { FormMessage, SubmitButton } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { User } from "@/lib/types/auth";

type Feedback = { tone: "error" | "success"; text: string } | null;

/** Account page: display name, phone, notification channels, password change. */
export default function AccountPanel() {
  const { status, user } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status === "anonymous") router.replace("/login?next=/account");
  }, [status, router]);

  if (!user) {
    return <p className="text-sm text-zinc-500">Đang tải thông tin tài khoản…</p>;
  }

  return (
    <div className="flex flex-col gap-10">
      <AccountSummary user={user} />
      <ProfileForm user={user} />
      <NotificationSettings />
      <PasswordForm />
    </div>
  );
}

function AccountSummary({ user }: { user: User }) {
  const joined = new Intl.DateTimeFormat("vi-VN", { dateStyle: "long", timeZone: "Asia/Ho_Chi_Minh" }).format(
    new Date(user.createdAt),
  );
  return (
    <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 rounded-xl border border-zinc-200 p-5 text-sm dark:border-zinc-800">
      <dt className="text-zinc-500">Email</dt>
      <dd className="font-medium">{user.email}</dd>
      <dt className="text-zinc-500">Vai trò</dt>
      <dd>
        {user.role === "ADMIN" ? "Quản trị viên" : "Người dùng"}
        {user.owner && " · Chủ quán"}
      </dd>
      <dt className="text-zinc-500">Telegram</dt>
      <dd>{user.telegramLinked ? "Đã liên kết" : "Chưa liên kết"}</dd>
      <dt className="text-zinc-500">Tham gia</dt>
      <dd>{joined}</dd>
    </dl>
  );
}

function ProfileForm({ user }: { user: User }) {
  const { authRequest, setUser } = useAuth();
  const [pending, setPending] = useState(false);
  const [feedback, setFeedback] = useState<Feedback>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const phone = String(form.get("phone") ?? "").trim();
    setPending(true);
    setFeedback(null);
    setFieldErrors({});
    try {
      const updated = await authRequest<User>("/me", {
        method: "PATCH",
        body: { displayName: String(form.get("displayName")).trim(), phone: phone || null },
      });
      setUser(updated);
      setFeedback({ tone: "success", text: "Đã lưu thông tin" });
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) setFieldErrors(err.fieldErrors);
      else setFeedback({ tone: "error", text: err instanceof ApiError ? err.message : "Lưu thất bại" });
    } finally {
      setPending(false);
    }
  }

  return (
    <section className="flex flex-col gap-4">
      <h2 className="text-lg font-semibold">Thông tin cá nhân</h2>
      <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
        {feedback && <FormMessage tone={feedback.tone}>{feedback.text}</FormMessage>}
        <FormField
          label="Tên hiển thị"
          name="displayName"
          defaultValue={user.displayName}
          maxLength={100}
          required
          disabled={pending}
          error={fieldErrors.displayName}
        />
        <FormField
          label="Số điện thoại"
          name="phone"
          type="tel"
          defaultValue={user.phone ?? ""}
          placeholder="0912345678"
          disabled={pending}
          error={fieldErrors.phone}
        />
        <div>
          <SubmitButton pending={pending}>Lưu thay đổi</SubmitButton>
        </div>
      </form>
    </section>
  );
}

function PasswordForm() {
  const { authRequest } = useAuth();
  const [pending, setPending] = useState(false);
  const [feedback, setFeedback] = useState<Feedback>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const formEl = e.currentTarget;
    const form = new FormData(formEl);
    const newPassword = String(form.get("newPassword"));
    if (newPassword !== String(form.get("confirmPassword"))) {
      setFieldErrors({ confirmPassword: "Mật khẩu nhập lại không khớp" });
      return;
    }
    setPending(true);
    setFeedback(null);
    setFieldErrors({});
    try {
      await authRequest<void>("/auth/password", {
        method: "POST",
        body: { currentPassword: String(form.get("currentPassword")), newPassword },
      });
      formEl.reset();
      setFeedback({ tone: "success", text: "Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất." });
    } catch (err) {
      if (err instanceof ApiError && err.code === "WRONG_PASSWORD") setFieldErrors({ currentPassword: err.message });
      else if (err instanceof ApiError && err.code === "SAME_PASSWORD") setFieldErrors({ newPassword: err.message });
      else if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) setFieldErrors(err.fieldErrors);
      else setFeedback({ tone: "error", text: err instanceof ApiError ? err.message : "Đổi mật khẩu thất bại" });
    } finally {
      setPending(false);
    }
  }

  return (
    <section className="flex flex-col gap-4">
      <h2 className="text-lg font-semibold">Đổi mật khẩu</h2>
      <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
        {feedback && <FormMessage tone={feedback.tone}>{feedback.text}</FormMessage>}
        <FormField
          label="Mật khẩu hiện tại"
          name="currentPassword"
          type="password"
          autoComplete="current-password"
          required
          disabled={pending}
          error={fieldErrors.currentPassword}
        />
        <FormField
          label="Mật khẩu mới"
          name="newPassword"
          type="password"
          autoComplete="new-password"
          minLength={8}
          maxLength={72}
          required
          disabled={pending}
          error={fieldErrors.newPassword}
          hint="Từ 8 đến 72 ký tự"
        />
        <FormField
          label="Nhập lại mật khẩu mới"
          name="confirmPassword"
          type="password"
          autoComplete="new-password"
          required
          disabled={pending}
          error={fieldErrors.confirmPassword}
        />
        <div>
          <SubmitButton pending={pending}>Đổi mật khẩu</SubmitButton>
        </div>
      </form>
    </section>
  );
}
