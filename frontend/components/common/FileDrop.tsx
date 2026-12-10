"use client";

import { FileText, ImageUp, X } from "lucide-react";
import { useCallback, useId, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

type Props = {
  file: File | null;
  onChange: (file: File | null) => void;
  disabled?: boolean;
  /** shown under the call to action */
  hint?: string;
  accept?: string;
  /** link text in the call to action */
  label?: string;
  /** larger files are kept but marked as an error */
  maxBytes?: number;
};

const MB = 1024 * 1024;

/** Ref callback: shows a local file in an <img> and frees the object URL when the element goes away. */
function showFile(img: HTMLImageElement | null, file: File) {
  if (!img) return;
  const url = URL.createObjectURL(file);
  img.src = url;
  return () => URL.revokeObjectURL(url);
}

/** One file: drag and drop or pick from the device, with a preview (images) and a remove button. */
export function FileDrop({
  file,
  onChange,
  disabled,
  hint = "JPG, PNG, WebP · tối đa 10 MB",
  accept = "image/jpeg,image/png,image/webp",
  label = "chọn ảnh từ máy",
  maxBytes = 10 * MB,
}: Props) {
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [over, setOver] = useState(false);
  // stable per file, so typing elsewhere in the form does not reload the preview
  const preview = useCallback((img: HTMLImageElement | null) => (file ? showFile(img, file) : undefined), [file]);
  function pick(files: FileList | null) {
    const f = files?.[0];
    if (f) onChange(f);
    if (input.current) input.current.value = "";
  }

  if (file) {
    const tooBig = file.size > maxBytes;
    return (
      <div className={cn("flex items-center gap-3 rounded-lg border bg-card p-2.5", tooBig && "border-destructive-border bg-destructive-soft")}>
        {file.type.startsWith("image/") ? (
          // eslint-disable-next-line @next/next/no-img-element -- local file preview
          <img ref={preview} alt="" className="size-14 shrink-0 rounded-md border object-cover" />
        ) : (
          <span className="flex size-14 shrink-0 items-center justify-center rounded-md bg-muted text-muted-foreground">
            <FileText className="size-6" aria-hidden />
          </span>
        )}
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="truncate text-sm font-medium">{file.name}</span>
          {tooBig ? (
            <span role="alert" className="text-xs text-destructive-foreground">
              Tệp {(file.size / MB).toFixed(1)} MB, vượt giới hạn {Math.round(maxBytes / MB)} MB
            </span>
          ) : (
            <span className="text-xs text-muted-foreground tabular-nums">{(file.size / MB).toFixed(1)} MB</span>
          )}
        </div>
        <Button type="button" variant="ghost" size="icon-sm" onClick={() => onChange(null)} disabled={disabled} aria-label={`Bỏ tệp ${file.name}`}>
          <X aria-hidden />
        </Button>
      </div>
    );
  }

  return (
    <label
      htmlFor={id}
      onDragOver={(e) => {
        e.preventDefault();
        if (!disabled) setOver(true);
      }}
      onDragLeave={() => setOver(false)}
      onDrop={(e) => {
        e.preventDefault();
        setOver(false);
        if (!disabled) pick(e.dataTransfer.files);
      }}
      className={cn(
        "flex cursor-pointer flex-col items-center gap-1.5 rounded-lg border-[1.5px] border-dashed border-violet-300 bg-violet-50/50 p-6 text-center transition-colors hover:bg-violet-50 focus-within:ring-[3px] focus-within:ring-ring/25",
        over && "border-primary bg-violet-50",
        disabled && "pointer-events-none opacity-60",
      )}
    >
      <span className="flex size-10 items-center justify-center rounded-[10px] border border-violet-200 bg-card text-primary">
        <ImageUp className="size-5" aria-hidden />
      </span>
      <span className="text-sm">
        <b className="font-semibold">Kéo thả vào đây</b> hoặc <span className="text-primary underline-offset-2 hover:underline">{label}</span>
      </span>
      <span className="text-xs text-muted-foreground">{hint}</span>
      <input ref={input} id={id} type="file" accept={accept} className="sr-only" onChange={(e) => pick(e.target.files)} disabled={disabled} />
    </label>
  );
}
