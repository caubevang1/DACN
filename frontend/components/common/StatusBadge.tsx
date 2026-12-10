import { Badge } from "@/components/ui/badge";
import type { StatusLook } from "@/lib/ui/status";

/** Badge for a status computed in lib/ui/status (text plus colour dot, never colour alone). */
export function StatusBadge({ status, className }: { status: StatusLook; className?: string }) {
  return (
    <Badge variant={status.variant} dot={status.dot} className={className}>
      {status.label}
    </Badge>
  );
}
