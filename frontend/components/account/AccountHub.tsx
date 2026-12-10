"use client";

import { Bell, CalendarDays, Heart, LogOut, ShieldCheck, Store, UserRound, Wrench, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { Loading } from "@/components/common/Loading";
import { Badge } from "@/components/ui/badge";
import { useAuth } from "@/lib/auth/AuthProvider";

type Card = { href?: string; onClick?: () => void; icon: LucideIcon; title: string; text: string; muted?: boolean };

const CARD =
  "flex min-h-[150px] cursor-pointer flex-col gap-1.5 rounded-card border border-divider p-5 text-left shadow-[0_4px_16px_rgb(0_0_0/.10)] transition-shadow hover:shadow-[0_8px_24px_rgb(0_0_0/.14)] focus-visible:ring-2 focus-visible:ring-foreground focus-visible:outline-none";

/** "Tài khoản": who is signed in, then one card per place to go. */
export default function AccountHub() {
  const { status, user, logout } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status === "anonymous") router.replace("/login?next=/account");
  }, [status, router]);

  if (!user) return <Loading label="Đang tải thông tin tài khoản…" />;

  const cards: Card[] = [
    { href: "/account/profile", icon: UserRound, title: "Thông tin cá nhân", text: "Tên hiển thị, email, số điện thoại để quán liên hệ" },
    { href: "/account/profile#security", icon: ShieldCheck, title: "Đăng nhập và bảo mật", text: "Đổi mật khẩu, đăng xuất khỏi các thiết bị" },
    { href: "/account/profile#notifications", icon: Bell, title: "Nhận thông báo", text: "Thông báo trình duyệt, liên kết Telegram" },
    { href: "/booking", icon: CalendarDays, title: "Đơn của tôi", text: "Đơn sắp tới và lịch sử đặt phòng" },
    { href: "/saved", icon: Heart, title: "Quán đã lưu", text: "Những quán bạn thả tim để đặt lại nhanh" },
    user.owner
      ? { href: "/owner", icon: Store, title: "Quán của tôi", text: "Chuyển sang chế độ chủ quán: lịch đặt, bảng giá, bài đăng" }
      : { href: "/owner/claim", icon: Store, title: "Bạn là chủ quán?", text: "Nhận quán để tự cập nhật giá, giờ mở cửa và nhận đặt online" },
  ];
  if (user.role === "ADMIN") cards.push({ href: "/admin", icon: Wrench, title: "Quản trị", text: "Quán, nguồn dữ liệu, đề xuất và yêu cầu" });
  cards.push({
    icon: LogOut,
    title: "Đăng xuất",
    text: "Thoát khỏi tài khoản trên thiết bị này",
    muted: true,
    onClick: async () => {
      await logout();
      router.replace("/");
    },
  });

  return (
    <div className="flex flex-col gap-9 max-md:gap-6">
      <div className="flex flex-col gap-1.5">
        <h1 className="text-[26px] leading-8 font-semibold tracking-[-.01em] md:text-[32px] md:leading-[38px]">Tài khoản</h1>
        <div className="flex flex-wrap items-center gap-2">
          <span>
            <b className="font-semibold">{user.displayName}</b>
            <span className="text-text-secondary">, {user.email}</span>
          </span>
          <Badge variant={user.role === "ADMIN" ? "info" : "neutral"}>{user.role === "ADMIN" ? "Quản trị viên" : "Người dùng"}</Badge>
          {user.owner && <Badge variant="primary">Chủ quán</Badge>}
        </div>
      </div>
      <ul className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {cards.map((c) => {
          const body = (
            <>
              <c.icon className="mb-3 size-[30px] stroke-[1.6]" aria-hidden />
              <b className="font-semibold">{c.title}</b>
              <span className="text-sm text-text-secondary">{c.text}</span>
            </>
          );
          return (
            <li key={c.title} className="flex">
              {c.href ? (
                <Link href={c.href} className={`${CARD} flex-1`}>
                  {body}
                </Link>
              ) : (
                <button type="button" onClick={c.onClick} className={`${CARD} flex-1 ${c.muted ? "bg-background" : ""}`}>
                  {body}
                </button>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
