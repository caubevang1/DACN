"use client";

import { ChevronRight, Eye, PencilLine } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import NotificationSettings, { SettingRow } from "@/components/account/NotificationSettings";
import PasswordField from "@/components/auth/PasswordField";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { FormField } from "@/components/common/Field";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { User } from "@/lib/types/auth";
import { relativeTime } from "@/lib/ui/time";

type Editing = "displayName" | "phone" | "password" | null;

/** Personal details, sign-in and notifications as rows edited in place, with a note on what venues see. */
export default function AccountProfile() {
  const { status, user } = useAuth();
  const router = useRouter();
  const [editing, setEditing] = useState<Editing>(null);

  useEffect(() => {
    if (status === "anonymous") router.replace("/login?next=/account/profile");
  }, [status, router]);

  if (!user) return <Loading label="Đang tải thông tin tài khoản…" />;

  const edit = (key: Editing) => (
    <Button variant="link" onClick={() => setEditing(editing === key ? null : key)} disabled={editing != null && editing !== key}>
      {editing === key ? "Hủy" : "Sửa"}
    </Button>
  );

  return (
    <div className="flex flex-col">
      <nav aria-label="Đường dẫn" className="mb-2 flex items-center gap-1.5 text-sm">
        <Link href="/account" className="font-medium underline underline-offset-2">
          Tài khoản
        </Link>
        <ChevronRight className="size-4 text-muted-foreground" aria-hidden />
        <span>Thông tin cá nhân</span>
      </nav>
      <h1 className="mb-6 text-[26px] leading-8 font-semibold tracking-[-.01em] md:text-[32px] md:leading-[38px]">Thông tin cá nhân</h1>

      <div className="flex flex-col items-start gap-20 lg:flex-row max-lg:gap-10">
        <div className="flex w-full min-w-0 flex-1 flex-col">
          <SettingRow
            title="Tên hiển thị"
            value={editing === "displayName" ? "Quán thấy tên này khi bạn đặt phòng." : user.displayName}
            action={edit("displayName")}
          >
            {editing === "displayName" && <DetailForm user={user} field="displayName" onDone={() => setEditing(null)} />}
          </SettingRow>
          <SettingRow title="Email" value={`${user.email} · dùng để đăng nhập, không đổi được`} />
          <SettingRow
            title="Số điện thoại"
            value={editing === "phone" ? "Quán gọi số này khi cần xác nhận đơn." : (user.phone ?? "Chưa có")}
            action={edit("phone")}
          >
            {editing === "phone" && <DetailForm user={user} field="phone" onDone={() => setEditing(null)} />}
          </SettingRow>

          <h2 id="security" className="mt-10 scroll-mt-28 text-[22px] leading-7 font-semibold">
            Đăng nhập và bảo mật
          </h2>
          <SettingRow
            title="Mật khẩu"
            value={`Cập nhật lần cuối ${relativeTime(user.passwordChangedAt ?? user.createdAt)
              .toLowerCase()
              .replace(/^(\d\d\/)/, "ngày $1")}`}
            action={edit("password")}
          >
            {editing === "password" && <PasswordForm onDone={() => setEditing(null)} />}
          </SettingRow>
          <SignOutEverywhere />

          <h2 id="notifications" className="mt-10 scroll-mt-28 text-[22px] leading-7 font-semibold">
            Nhận thông báo
          </h2>
          <NotificationSettings />
        </div>

        <aside className="flex w-full flex-col gap-7 rounded-card border border-border-soft p-7 lg:w-[340px] lg:shrink-0">
          <div className="flex flex-col gap-2">
            <Eye className="size-6 stroke-[1.6]" aria-hidden />
            <b className="text-lg font-semibold">Quán thấy những gì?</b>
            <p className="text-sm text-text-secondary">
              Chỉ tên hiển thị, số điện thoại và số người của đơn bạn đặt. Email không bao giờ được gửi cho quán.
            </p>
          </div>
          <div className="h-px bg-divider" />
          <div className="flex flex-col gap-2">
            <PencilLine className="size-6 stroke-[1.6]" aria-hidden />
            <b className="text-lg font-semibold">Thông tin nào sửa được?</b>
            <p className="text-sm text-text-secondary">Tên và số điện thoại sửa bất cứ lúc nào. Muốn đổi email, hãy tạo tài khoản mới.</p>
          </div>
        </aside>
      </div>
    </div>
  );
}

/** Edits the display name or the phone in place. */
function DetailForm({ user, field, onDone }: { user: User; field: "displayName" | "phone"; onDone: () => void }) {
  const { authRequest, setUser } = useAuth();
  const [value, setValue] = useState(field === "phone" ? (user.phone ?? "") : user.displayName);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setPending(true);
    setError(null);
    try {
      const body =
        field === "phone" ? { displayName: user.displayName, phone: value.trim() || null } : { displayName: value.trim(), phone: user.phone };
      setUser(await authRequest<User>("/me", { method: "PATCH", body }));
      toast.success("Đã lưu thông tin");
      onDone();
    } catch (err) {
      setError(err instanceof ApiError ? (err.fieldErrors[field] ?? err.message) : "Lưu thất bại");
      setPending(false);
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3.5" noValidate>
      {field === "phone" ? (
        <FormField
          label="Số điện thoại"
          name="phone"
          type="tel"
          inputMode="tel"
          autoComplete="tel"
          value={value}
          onChange={(e) => setValue(e.target.value)}
          placeholder="0912345678"
          autoFocus
          disabled={pending}
          error={error}
          className="[&_input]:tabular-nums"
        />
      ) : (
        <FormField
          label="Tên hiển thị"
          name="displayName"
          value={value}
          onChange={(e) => setValue(e.target.value)}
          maxLength={100}
          required
          autoFocus
          disabled={pending}
          error={error}
        />
      )}
      <Button type="submit" variant="tool" className="self-start" loading={pending}>
        Lưu thay đổi
      </Button>
    </form>
  );
}

function PasswordForm({ onDone }: { onDone: () => void }) {
  const { authRequest, user, setUser } = useAuth();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const newPassword = String(form.get("newPassword"));
    if (newPassword !== String(form.get("confirmPassword"))) {
      setFieldErrors({ confirmPassword: "Mật khẩu nhập lại không khớp" });
      return;
    }
    setPending(true);
    setError(null);
    setFieldErrors({});
    try {
      await authRequest<void>("/auth/password", { method: "POST", body: { currentPassword: String(form.get("currentPassword")), newPassword } });
      if (user) setUser({ ...user, passwordChangedAt: new Date().toISOString() });
      toast.success("Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất.");
      onDone();
    } catch (err) {
      if (err instanceof ApiError && err.code === "WRONG_PASSWORD") setFieldErrors({ currentPassword: err.message });
      else if (err instanceof ApiError && err.code === "SAME_PASSWORD") setFieldErrors({ newPassword: err.message });
      else if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) setFieldErrors(err.fieldErrors);
      else setError(err instanceof ApiError ? err.message : "Đổi mật khẩu thất bại");
      setPending(false);
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3.5" noValidate>
      {/* tells the password manager which saved account to update */}
      <input type="email" name="username" autoComplete="username" value={user?.email ?? ""} readOnly hidden />
      <PasswordField
        label="Mật khẩu hiện tại"
        name="currentPassword"
        autoComplete="current-password"
        required
        autoFocus
        disabled={pending}
        error={fieldErrors.currentPassword}
      />
      <PasswordField
        meter
        label="Mật khẩu mới"
        name="newPassword"
        autoComplete="new-password"
        minLength={8}
        maxLength={72}
        required
        disabled={pending}
        error={fieldErrors.newPassword}
        hint="ít nhất 8 ký tự"
      />
      <PasswordField
        label="Nhập lại mật khẩu mới"
        name="confirmPassword"
        autoComplete="new-password"
        required
        disabled={pending}
        error={fieldErrors.confirmPassword}
      />
      {error && <Notice tone="danger">{error}</Notice>}
      <Button type="submit" variant="tool" className="self-start" loading={pending}>
        Đổi mật khẩu
      </Button>
    </form>
  );
}

function SignOutEverywhere() {
  const { logoutEverywhere } = useAuth();
  const router = useRouter();
  const [asking, setAsking] = useState(false);
  const [pending, setPending] = useState(false);

  async function confirm() {
    setPending(true);
    try {
      await logoutEverywhere();
      toast.success("Đã đăng xuất khỏi mọi thiết bị.");
      router.replace("/login");
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Không đăng xuất được, vui lòng thử lại");
      setPending(false);
      setAsking(false);
    }
  }

  return (
    <>
      <SettingRow
        title="Đăng xuất khỏi mọi thiết bị"
        value="Kể cả thiết bị này. Dùng khi bạn đăng nhập ở máy lạ hoặc mất điện thoại."
        action={
          <Button variant="outline" onClick={() => setAsking(true)}>
            Đăng xuất tất cả
          </Button>
        }
      />
      <ConfirmDialog
        open={asking}
        onOpenChange={(o) => !pending && setAsking(o)}
        title="Đăng xuất khỏi mọi thiết bị?"
        description="Mọi thiết bị đang đăng nhập tài khoản này, kể cả thiết bị này, sẽ phải đăng nhập lại."
        confirmLabel="Đăng xuất tất cả"
        cancelLabel="Thôi"
        destructive
        pending={pending}
        onConfirm={() => void confirm()}
      />
    </>
  );
}
