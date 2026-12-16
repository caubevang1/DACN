"use client";

import { useEffect, useState } from "react";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { ApproveAllPreview } from "@/lib/types/pipeline";

const HELD_BACK =
  "Gồm đề xuất gộp quán, có cảnh báo hoặc lỗi, vị trí gần đúng hoặc khác phường, dữ liệu quán đã đổi (trừ sự kiện), hay vướng quy tắc 30 ngày.";

type Props = {
  /** query string of the approve-all call, e.g. "?type=EVENT" */
  query: string;
  /** " loại sự kiện", or empty for every type */
  typeLabel: string;
  /** some of the queue is left for the next click */
  limit: number | null;
  pending: boolean;
  onClose: () => void;
  onConfirm: (items: ApproveAllPreview["items"]) => void;
};

/** Asks before approving the whole queue: how many go through, how many of them the AI was unsure about. Mount it to open it. */
export function ApproveAllDialog({ query, typeLabel, limit, pending, onClose, onConfirm }: Props) {
  const { authRequest } = useAuth();
  const [preview, setPreview] = useState<ApproveAllPreview | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    authRequest<ApproveAllPreview>(`/admin/proposals/approve-all/preview${query}`, { signal: controller.signal })
      .then(setPreview)
      .catch((e: unknown) => {
        if (!controller.signal.aborted) setError(e instanceof ApiError ? e.message : "Không tải được số đề xuất sẽ duyệt");
      });
    return () => controller.abort();
  }, [authRequest, query]);

  const none = preview?.approvable === 0;
  const low = preview?.lowConfidence ?? 0;

  return (
    <ConfirmDialog
      open
      onOpenChange={(o) => !o && onClose()}
      title={
        !preview
          ? `Duyệt tất cả đề xuất${typeLabel}?`
          : none
            ? "Không có đề xuất nào duyệt hàng loạt được"
            : `Duyệt ${preview.approvable} đề xuất${typeLabel} đang chờ?`
      }
      confirmLabel={low > 0 ? "Vẫn duyệt tất cả" : "Duyệt tất cả"}
      pending={pending}
      disabled={!preview || none || !!error}
      onConfirm={() => preview && onConfirm(preview.items)}
    >
      {error ? (
        <Notice tone="danger">{error}</Notice>
      ) : !preview ? (
        <Loading label="Đang kiểm tra hàng chờ…" />
      ) : (
        <div className="flex flex-col gap-4">
          {low > 0 && (
            <Notice tone="warning" title={`${low} đề xuất có độ tin cậy dưới ${Math.round(preview.threshold * 100)}%`}>
              Nội dung AI đọc được có thể sai. Bạn có chắc chắn muốn duyệt không?
            </Notice>
          )}
          {!none && low === 0 && <p>Bảng giá đã lên lịch sẽ áp dụng từ ngày có hiệu lực.</p>}
          {preview.heldBack > 0 && (
            <p className="text-sm text-text-secondary">
              <b className="font-semibold text-foreground">{preview.heldBack} đề xuất được giữ lại để xem từng cái.</b> {HELD_BACK}
            </p>
          )}
          {preview.more && limit != null && (
            <p className="text-sm text-text-secondary">Mỗi lần xử lý tối đa {limit} đề xuất; bấm lại để duyệt phần còn lại.</p>
          )}
        </div>
      )}
    </ConfirmDialog>
  );
}
