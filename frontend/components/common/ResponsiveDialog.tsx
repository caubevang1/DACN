"use client";

import type { ReactNode } from "react";
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { useIsMobile } from "@/hooks/use-media-query";
import { cn } from "@/lib/utils";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** shown in the title bar, centred */
  title: ReactNode;
  /** first line of the body; also read out as the dialog's description */
  description?: ReactNode;
  children?: ReactNode;
  /** footer row: put a link-style action first (it sits on the left) and the main button last */
  footer?: ReactNode;
  /** desktop width, e.g. "sm:max-w-[720px]" (default 512px) */
  className?: string;
  /** asks before something that cannot be undone: no closing by clicking outside */
  alert?: boolean;
  /** while an action runs the dialog cannot be closed */
  busy?: boolean;
};

/**
 * Style A dialog: title bar with × on the left, scrolling body, footer with a divider.
 * Below md it slides up from the bottom as a sheet with a grab handle.
 */
export function ResponsiveDialog({ open, onOpenChange, title, description, children, footer, className, alert, busy }: Props) {
  const mobile = useIsMobile();
  const guard = (e: Event) => (alert || busy) && e.preventDefault();

  return (
    <Dialog open={open} onOpenChange={(o) => !busy && onOpenChange(o)}>
      <DialogContent
        role={alert ? "alertdialog" : "dialog"}
        // no description: say so, or Radix warns
        {...(description ? {} : { "aria-describedby": undefined })}
        onInteractOutside={guard}
        onEscapeKeyDown={(e) => busy && e.preventDefault()}
        className={cn(
          mobile
            ? "top-auto bottom-0 left-0 max-h-[92dvh] max-w-none translate-x-0 translate-y-0 rounded-t-sheet rounded-b-none data-[state=closed]:zoom-out-100 data-[state=closed]:slide-out-to-bottom data-[state=open]:zoom-in-100 data-[state=open]:slide-in-from-bottom sm:max-w-none"
            : className,
        )}
      >
        {mobile && <div className="absolute top-2 left-1/2 h-1 w-9 -translate-x-1/2 rounded-full bg-zinc-300" aria-hidden />}
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        {(description || children) && (
          <DialogBody>
            {description && <DialogDescription>{description}</DialogDescription>}
            {children}
          </DialogBody>
        )}
        {footer && (
          <DialogFooter className={cn("[&>:first-child:not(:only-child)]:mr-auto", mobile && "pb-[max(1rem,env(safe-area-inset-bottom))]")}>
            {footer}
          </DialogFooter>
        )}
      </DialogContent>
    </Dialog>
  );
}
