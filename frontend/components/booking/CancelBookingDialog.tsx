"use client";

import { useState } from "react";
import { BARE_INPUT, FieldBox } from "@/components/common/FieldGroup";
import { ResponsiveDialog } from "@/components/common/ResponsiveDialog";
import { Button } from "@/components/ui/button";
import type { Booking } from "@/lib/types/booking";

type Props = {
  booking: Booking | null;
  /** "20:00–22:00 hôm nay" */
  when: string;
  pending: boolean;
  onClose: () => void;
  onConfirm: (reason: string) => void;
};

const MAX_REASON = 200;

/** Asks before cancelling; the optional reason goes to the venue with the cancellation. */
export default function CancelBookingDialog({ booking, when, pending, onClose, onConfirm }: Props) {
  const [reason, setReason] = useState("");
  const [shownFor, setShownFor] = useState<number | null>(null);
  // a new booking starts with an empty reason
  if (booking && booking.id !== shownFor) {
    setShownFor(booking.id);
    setReason("");
  }
  return (
    <ResponsiveDialog
      open={booking != null}
      onOpenChange={(o) => !o && onClose()}
      title="Hủy đơn"
      alert
      busy={pending}
      className="sm:max-w-[520px]"
      footer={
        <>
          <Button variant="link" onClick={onClose} disabled={pending}>
            Giữ đơn
          </Button>
          <Button variant="destructive" size="lg" loading={pending} onClick={() => onConfirm(reason.trim())}>
            Hủy đơn
          </Button>
        </>
      }
    >
      {booking && (
        <div className="flex flex-col gap-4">
          <h3 className="text-lg font-semibold">Bạn chắc muốn hủy đơn này?</h3>
          <p className="text-text-secondary">
            {booking.roomName} tại {booking.venueName}, {when}. Quán sẽ được báo ngay và khung giờ được mở lại cho người khác.
          </p>
          <FieldBox
            label="Lý do (không bắt buộc)"
            htmlFor="cancel-reason"
            hint={reason.length > MAX_REASON - 40 ? `${reason.length}/${MAX_REASON}` : undefined}
          >
            <input
              id="cancel-reason"
              value={reason}
              maxLength={MAX_REASON}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Ví dụ: đổi kế hoạch"
              className={BARE_INPUT}
            />
          </FieldBox>
        </div>
      )}
    </ResponsiveDialog>
  );
}
