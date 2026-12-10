"use client";

import { LogOut, Menu, Settings, Shield, Store } from "lucide-react";
import Link from "next/link";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import type { User } from "@/lib/types/auth";
import { cn } from "@/lib/utils";

/** Initials for the avatar: first letters of the last two words ("Nguyễn Minh Anh" -> "MA"). */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return "?";
  const picked = words.length === 1 ? [words[0]] : words.slice(-2);
  return picked
    .map((w) => w[0])
    .join("")
    .toUpperCase();
}

export function Avatar({ name, className }: { name: string; className?: string }) {
  return (
    <span
      className={cn(
        "inline-flex size-8 shrink-0 items-center justify-center rounded-full bg-accent text-[13px] font-semibold text-accent-foreground",
        className,
      )}
    >
      {initials(name)}
    </span>
  );
}

type Props = { user: User; onLogout: () => void };

/** Account pill (menu icon + avatar): account, owner and admin areas. Bookings, notices and saved venues have their own links. */
export default function UserMenu({ user, onLogout }: Props) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        className="flex h-[42px] cursor-pointer items-center gap-2.5 rounded-full border border-border-soft bg-card pr-1.5 pl-3.5 outline-none transition-shadow hover:shadow-[0_2px_6px_rgb(0_0_0/0.12)] focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
        aria-label={`Menu tài khoản ${user.displayName}`}
      >
        <Menu className="size-4" aria-hidden />
        <Avatar name={user.displayName} />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-56">
        <DropdownMenuLabel className="flex flex-col">
          <span className="truncate">{user.displayName}</span>
          <span className="truncate text-xs font-normal text-muted-foreground">{user.email}</span>
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        <DropdownMenuItem asChild>
          <Link href="/account">
            <Settings aria-hidden /> Tài khoản
          </Link>
        </DropdownMenuItem>
        {(user.owner || user.role === "ADMIN") && <DropdownMenuSeparator />}
        {user.owner && (
          <DropdownMenuItem asChild>
            <Link href="/owner">
              <Store aria-hidden /> Quán của tôi
            </Link>
          </DropdownMenuItem>
        )}
        {user.role === "ADMIN" && (
          <DropdownMenuItem asChild>
            <Link href="/admin/venues">
              <Shield aria-hidden /> Quản trị
            </Link>
          </DropdownMenuItem>
        )}
        <DropdownMenuSeparator />
        <DropdownMenuItem onSelect={onLogout}>
          <LogOut aria-hidden /> Đăng xuất
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
