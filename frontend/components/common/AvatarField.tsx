"use client";

import { ImageUp, Undo2 } from "lucide-react";
import { useRef, useState } from "react";
import { toast } from "sonner";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AvatarView } from "@/lib/types/admin";

const MAX_BYTES = 10 * 1024 * 1024;
const SOURCE_LABEL = { UPLOAD: "Ảnh tải lên", FANPAGE: "Ảnh đại diện fanpage" } as const;

/**
 * Venue avatar with immediate upload / removal, outside the surrounding form's save.
 * {@code path}: /admin/venues/{id}/avatar or /owner/venues/{id}/avatar.
 */
export function AvatarField({ path, name, initial, disabled }: { path: string; name: string; initial: AvatarView; disabled?: boolean }) {
  const { authRequest } = useAuth();
  const input = useRef<HTMLInputElement>(null);
  const [avatar, setAvatar] = useState(initial);
  const [pending, setPending] = useState<"upload" | "remove" | null>(null);

  async function send(kind: "upload" | "remove", init: { method: "PUT" | "DELETE"; body?: FormData }, done: string) {
    setPending(kind);
    try {
      setAvatar(await authRequest<AvatarView>(path, init));
      toast.success(done);
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Không cập nhật được ảnh");
    } finally {
      setPending(null);
    }
  }

  function pick(file: File | undefined) {
    if (!file) return;
    if (file.size > MAX_BYTES) {
      toast.error("Ảnh quá lớn (tối đa 10 MB)");
      return;
    }
    const body = new FormData();
    body.append("file", file);
    void send("upload", { method: "PUT", body }, "Đã đổi ảnh đại diện");
  }

  return (
    <div className="col-span-2 flex items-center gap-4">
      <VenueThumb name={name} src={avatar.url} className="size-16 rounded-[14px] text-[22px]" />
      <div className="flex min-w-0 flex-col gap-2">
        <div className="text-sm">
          <span className="font-medium">Ảnh đại diện</span>
          <span className="text-muted-foreground"> · {avatar.source ? SOURCE_LABEL[avatar.source] : "Chưa có ảnh"}</span>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            loading={pending === "upload"}
            disabled={disabled || pending != null}
            onClick={() => input.current?.click()}
          >
            <ImageUp aria-hidden />
            Đổi ảnh
          </Button>
          {avatar.source === "UPLOAD" && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              loading={pending === "remove"}
              disabled={disabled || pending != null}
              onClick={() => void send("remove", { method: "DELETE" }, "Đã gỡ ảnh tải lên")}
            >
              <Undo2 aria-hidden />
              Gỡ ảnh tải lên
            </Button>
          )}
        </div>
      </div>
      <input
        ref={input}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        className="sr-only"
        tabIndex={-1}
        aria-hidden
        onChange={(e) => {
          // not part of the surrounding form: keep it from marking the form dirty
          e.stopPropagation();
          pick(e.target.files?.[0]);
          e.target.value = "";
        }}
      />
    </div>
  );
}
