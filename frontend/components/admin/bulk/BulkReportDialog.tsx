"use client";

import { ResponsiveDialog } from "@/components/common/ResponsiveDialog";
import { Button } from "@/components/ui/button";
import type { BulkReport } from "./useBulkAction";

/** What a bulk action left as it was, and why. */
export function BulkReportDialog({ report, onClose }: { report: BulkReport | null; onClose: () => void }) {
  return (
    <ResponsiveDialog
      open={report != null}
      onOpenChange={(o) => !o && onClose()}
      title={report && `${report.done > 0 ? report.doneText.replace(/\.$/, "") : "Không có mục nào được xử lý"} · bỏ qua ${report.skipped.length}`}
      description="Các mục dưới đây giữ nguyên. Mở từng mục để xem và xử lý tay."
      footer={
        <Button variant="tool" onClick={onClose}>
          Đã hiểu
        </Button>
      }
    >
      <ul className="text-sm">
        {report?.skipped.map((s) => (
          <li key={s.id} className="flex flex-col gap-0.5 border-b border-divider py-3 last:border-0">
            <b className="font-semibold">{s.label}</b>
            <span className="text-text-secondary">{s.reason}</span>
          </li>
        ))}
      </ul>
    </ResponsiveDialog>
  );
}
