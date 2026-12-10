"use client";

import { Send } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Field, FormField } from "@/components/common/Field";
import { MultiFileDrop, tooBig } from "@/components/common/MultiFileDrop";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

const MAX_TEXT = 20000;
const MAX_IMAGES = 5;

export type SharedPost = { text?: string; url?: string; file?: File | null };

/**
 * New post from the owner: text and/or up to five images, optional link. Links alone are rejected
 * because Facebook cannot be fetched; the backend says the same.
 */
export default function OwnerSubmitForm({
  venueId,
  initial,
  onSubmitted,
  footerClassName,
}: {
  venueId: number | string;
  initial?: SharedPost;
  onSubmitted?: () => void;
  /** classes of the button row, so a card can turn it into its footer */
  footerClassName?: string;
}) {
  const { authRequest } = useAuth();
  const [text, setText] = useState(initial?.text ?? "");
  const [url, setUrl] = useState(initial?.url ?? "");
  const [files, setFiles] = useState<File[]>(initial?.file ? [initial.file] : []);
  const [progress, setProgress] = useState<number | null>(null);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const linkOnly = url.trim() !== "" && text.trim() === "" && files.length === 0;

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (linkOnly) return;
    if (text.trim() === "" && files.length === 0) {
      setError("Dán nội dung bài hoặc chọn ảnh");
      return;
    }
    if (tooBig(files)) {
      setError("Có ảnh lớn hơn 10 MB, bỏ ảnh đó rồi gửi lại");
      return;
    }
    const form = new FormData();
    if (text.trim()) form.set("text", text.trim());
    if (url.trim()) form.set("url", url.trim());
    for (const f of files) form.append("file", f);
    setPending(true);
    setError(null);
    setProgress(files.length > 0 ? 0 : null);
    try {
      await authRequest(`/owner/venues/${venueId}/sources`, {
        method: "POST",
        body: form,
        onUploadProgress: files.length > 0 ? setProgress : undefined,
      });
      toast.success("Đã gửi bài", { description: "Hệ thống đang đọc bài, kết quả hiện trong danh sách và thông báo sau ít giây." });
      setText("");
      setUrl("");
      setFiles([]);
      onSubmitted?.();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại");
    } finally {
      setPending(false);
      setProgress(null);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col" noValidate>
      <div className="flex flex-col gap-[18px] p-6">
        {error && <Notice tone="danger">{error}</Notice>}
        <Field
          label="Nội dung bài"
          htmlFor="post-text"
          hint={
            <span className="tabular-nums">
              {text.length.toLocaleString("vi-VN")}/{MAX_TEXT.toLocaleString("vi-VN")} ký tự
            </span>
          }
        >
          <Textarea
            id="post-text"
            rows={6}
            maxLength={MAX_TEXT}
            value={text}
            onChange={(e) => setText(e.target.value)}
            disabled={pending}
            placeholder="Dán nội dung bài đăng trên fanpage: bảng giá mới, khuyến mãi, lịch nghỉ…"
            aria-describedby="post-text-hint"
          />
        </Field>
        <div className="flex flex-col gap-1.5">
          <span className="text-[13px] font-medium">Ảnh (bảng giá, poster, lịch nghỉ)</span>
          <MultiFileDrop
            files={files}
            onChange={setFiles}
            max={MAX_IMAGES}
            disabled={pending}
            progress={progress}
            hint={`JPG, PNG, WebP · tối đa ${MAX_IMAGES} ảnh, mỗi ảnh 10 MB`}
          />
        </div>
        <FormField
          label={
            <>
              Link bài gốc <span className="font-normal text-muted-foreground">(không bắt buộc)</span>
            </>
          }
          name="post-url"
          type="url"
          value={url}
          onChange={(e) => setUrl(e.target.value)}
          disabled={pending}
          placeholder="https://facebook.com/…"
        />
        {linkOnly && <Notice tone="warning">Hệ thống không mở được bài trên Facebook. Hãy dán thêm nội dung bài hoặc chụp ảnh bảng giá.</Notice>}
      </div>
      <div className={footerClassName ?? "px-5 pb-5"}>
        <Button type="submit" variant="tool" size="lg" loading={pending} disabled={linkOnly}>
          <Send aria-hidden />
          Gửi bài
        </Button>
      </div>
    </form>
  );
}
