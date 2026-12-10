"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

type Props = {
  path: string;
  label: string;
  /** toast after the job is queued */
  done: string;
  icon?: React.ReactNode;
  size?: "sm" | "default";
  className?: string;
};

/** Button that enqueues a background job (geocoding, duplicate scan); results show up under Proposals. */
export default function JobTrigger({ path, label, done, icon, size = "sm", className }: Props) {
  const { authRequest } = useAuth();
  const router = useRouter();
  const [pending, setPending] = useState(false);

  async function run() {
    setPending(true);
    try {
      await authRequest(path, { method: "POST" });
      toast.success(done, { action: { label: "Xem đề xuất", onClick: () => router.push("/admin/proposals") } });
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Không tạo được tác vụ");
    } finally {
      setPending(false);
    }
  }

  return (
    <Button type="button" variant="outline" size={size} onClick={() => void run()} loading={pending} className={className}>
      {icon}
      {label}
    </Button>
  );
}
