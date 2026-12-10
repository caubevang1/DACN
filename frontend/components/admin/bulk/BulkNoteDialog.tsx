"use client";

import { useState } from "react";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { Field } from "@/components/common/Field";
import { Textarea } from "@/components/ui/textarea";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: string;
  confirmLabel: string;
  pending?: boolean;
  /** one reason for every selected item */
  onConfirm: (note: string) => void;
};

/** Asks for the one reason sent with every rejected item. */
export function BulkNoteDialog({ open, onOpenChange, title, description, confirmLabel, pending, onConfirm }: Props) {
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);

  function confirm() {
    if (!note.trim()) {
      setError("Nhập lý do trước khi từ chối");
      return;
    }
    onConfirm(note.trim());
  }

  return (
    <ConfirmDialog
      open={open}
      onOpenChange={(o) => {
        onOpenChange(o);
        if (!o) setError(null);
      }}
      title={title}
      description={description}
      confirmLabel={confirmLabel}
      destructive
      pending={pending}
      onConfirm={confirm}
    >
      <Field label="Lý do" htmlFor="bulk-note" error={error}>
        <Textarea
          id="bulk-note"
          rows={3}
          value={note}
          maxLength={500}
          onChange={(e) => {
            setNote(e.target.value);
            setError(null);
          }}
          placeholder="Gửi kèm cho từng mục"
          disabled={pending}
          aria-invalid={error ? true : undefined}
        />
      </Field>
    </ConfirmDialog>
  );
}
