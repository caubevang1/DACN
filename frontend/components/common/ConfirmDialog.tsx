"use client";

import { Button } from "@/components/ui/button";
import { ResponsiveDialog } from "./ResponsiveDialog";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: React.ReactNode;
  description?: React.ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  destructive?: boolean;
  pending?: boolean;
  /** nothing to confirm (yet) */
  disabled?: boolean;
  onConfirm: () => void;
  /** extra content between the text and the buttons (a reason field, a summary) */
  children?: React.ReactNode;
};

/** Asks before an action that cannot be undone: a dialog on desktop, a bottom sheet on mobile. */
export function ConfirmDialog({
  open,
  onOpenChange,
  title,
  description,
  confirmLabel,
  cancelLabel = "Quay lại",
  destructive,
  pending,
  disabled,
  onConfirm,
  children,
}: Props) {
  return (
    <ResponsiveDialog
      open={open}
      onOpenChange={onOpenChange}
      title={title}
      description={description}
      alert
      busy={pending}
      footer={
        <>
          <Button variant="link" disabled={pending} onClick={() => onOpenChange(false)}>
            {cancelLabel}
          </Button>
          <Button variant={destructive ? "destructive" : "default"} loading={pending} disabled={disabled} onClick={onConfirm}>
            {confirmLabel}
          </Button>
        </>
      }
    >
      {children}
    </ResponsiveDialog>
  );
}
