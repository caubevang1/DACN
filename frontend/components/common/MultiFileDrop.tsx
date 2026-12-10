"use client";

import { FileText, ImageUp, X } from "lucide-react";
import { useCallback, useId, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

const MB = 1024 * 1024;

type Props = {
  files: File[];
  onChange: (files: File[]) => void;
  disabled?: boolean;
  /** at most this many files are kept */
  max: number;
  /** larger files are kept but marked as an error */
  maxBytes?: number;
  accept?: string;
  /** link text in the call to action */
  label?: string;
  /** under the call to action */
  hint: string;
  /** fraction of the whole upload sent (0–1) while it runs; split over the files by size */
  progress?: number | null;
};

/** True when a file is over the size limit, to block the submit. */
export const tooBig = (files: File[], maxBytes = 10 * MB) => files.some((f) => f.size > maxBytes);

/** Several files: drag and drop or pick, a row per file with its preview, size error and upload progress. */
export function MultiFileDrop({
  files,
  onChange,
  disabled,
  max,
  maxBytes = 10 * MB,
  accept = "image/jpeg,image/png,image/webp",
  label = "chọn ảnh từ máy",
  hint,
  progress = null,
}: Props) {
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [over, setOver] = useState(false);
  const full = files.length >= max;

  function pick(list: FileList | null) {
    if (list) onChange([...files, ...Array.from(list)].slice(0, max));
    if (input.current) input.current.value = "";
  }

  // bytes before each file, to turn the overall fraction into one per file
  const starts = files.map((_, i) => files.slice(0, i).reduce((n, f) => n + f.size, 0));
  const sent = progress == null ? null : progress * files.reduce((n, f) => n + f.size, 0);

  return (
    <div className="flex flex-col gap-2.5">
      {!full && (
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
            "flex cursor-pointer flex-col items-center gap-1.5 rounded-card border-[1.5px] border-dashed border-border-input p-7 text-center transition-colors hover:border-foreground focus-within:ring-[3px] focus-within:ring-ring/25",
            over && "border-foreground bg-muted/60",
            disabled && "pointer-events-none opacity-60",
          )}
        >
          <ImageUp className="size-7" aria-hidden />
          <span>
            <b className="font-semibold">Kéo thả vào đây</b> hoặc <span className="font-semibold underline underline-offset-2">{label}</span>
          </span>
          <span className="text-sm text-text-secondary">{hint}</span>
          <input
            ref={input}
            id={id}
            type="file"
            multiple
            accept={accept}
            className="sr-only"
            onChange={(e) => pick(e.target.files)}
            disabled={disabled}
          />
        </label>
      )}
      {files.length > 0 && (
        <ul className="flex flex-col gap-2" aria-label={`Tệp đã chọn, ${files.length} trên ${max}`}>
          {files.map((f, i) => {
            const own = sent == null ? null : Math.max(0, Math.min(1, (sent - starts[i]) / Math.max(f.size, 1)));
            return (
              <FileRow
                key={`${f.name}-${f.size}-${f.lastModified}`}
                file={f}
                maxBytes={maxBytes}
                progress={own}
                disabled={disabled}
                onRemove={() => onChange(files.filter((_, j) => j !== i))}
              />
            );
          })}
        </ul>
      )}
      {full && <span className="text-sm text-text-secondary">Đã chọn đủ {max} tệp.</span>}
    </div>
  );
}

type RowProps = { file: File; maxBytes: number; progress: number | null; disabled?: boolean; onRemove: () => void };

function FileRow({ file, maxBytes, progress, disabled, onRemove }: RowProps) {
  // stable per file, so typing elsewhere in the form does not reload the preview
  const preview = useCallback(
    (img: HTMLImageElement | null) => {
      if (!img) return;
      const url = URL.createObjectURL(file);
      img.src = url;
      return () => URL.revokeObjectURL(url);
    },
    [file],
  );
  const big = file.size > maxBytes;
  return (
    <li className={cn("flex items-center gap-3 rounded-xl border border-border-soft p-2.5", big && "border-destructive-border bg-destructive-soft")}>
      {file.type.startsWith("image/") ? (
        // eslint-disable-next-line @next/next/no-img-element -- local file preview
        <img ref={preview} alt="" className="size-12 shrink-0 rounded-lg object-cover" />
      ) : (
        <span className="flex size-12 shrink-0 items-center justify-center rounded-lg bg-muted">
          <FileText className="size-5" aria-hidden />
        </span>
      )}
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <span className="truncate text-sm font-medium">{file.name}</span>
        {big ? (
          <span role="alert" className="text-xs text-destructive-foreground">
            Tệp {(file.size / MB).toFixed(1)} MB, vượt giới hạn {Math.round(maxBytes / MB)} MB
          </span>
        ) : progress != null ? (
          <span className="flex items-center gap-2">
            <span
              className="h-1 flex-1 overflow-hidden rounded-full bg-muted"
              role="progressbar"
              aria-label={`Tải lên ${file.name}`}
              aria-valuenow={Math.round(progress * 100)}
              aria-valuemin={0}
              aria-valuemax={100}
            >
              <span className="block h-full bg-foreground transition-[width]" style={{ width: `${progress * 100}%` }} />
            </span>
            <span className="text-xs text-text-secondary tabular-nums">{Math.round(progress * 100)}%</span>
          </span>
        ) : (
          <span className="text-xs text-text-secondary tabular-nums">{(file.size / MB).toFixed(1)} MB</span>
        )}
      </div>
      <Button type="button" variant="ghost" size="icon-sm" onClick={onRemove} disabled={disabled} aria-label={`Bỏ tệp ${file.name}`}>
        <X aria-hidden />
      </Button>
    </li>
  );
}
