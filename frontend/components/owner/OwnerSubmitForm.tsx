"use client";

import { useState } from "react";
import { FormMessage, SubmitButton } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

const inputClass = "rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700";

export type SharedPost = { text?: string; url?: string; file?: File | null };

/**
 * New post from the owner: text and/or an image, optional link. Links alone are rejected
 * because Facebook cannot be fetched; the backend says the same.
 */
export default function OwnerSubmitForm({
  venueId,
  initial,
  onSubmitted,
}: {
  venueId: number | string;
  initial?: SharedPost;
  onSubmitted?: () => void;
}) {
  const { authRequest } = useAuth();
  const [text, setText] = useState(initial?.text ?? "");
  const [url, setUrl] = useState(initial?.url ?? "");
  const [file, setFile] = useState<File | null>(initial?.file ?? null);
  const [formKey, setFormKey] = useState(0);
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string } | null>(null);

  const linkOnly = url.trim() !== "" && text.trim() === "" && !file;

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (linkOnly) return;
    if (text.trim() === "" && !file) {
      setMessage({ tone: "error", text: "Dán nội dung bài hoặc chọn ảnh" });
      return;
    }
    if (file && file.size > 10 * 1024 * 1024) {
      setMessage({ tone: "error", text: "Ảnh lớn hơn 10 MB" });
      return;
    }
    const form = new FormData();
    if (text.trim()) form.set("text", text.trim());
    if (url.trim()) form.set("url", url.trim());
    if (file) form.set("file", file);
    setPending(true);
    setMessage(null);
    try {
      await authRequest(`/owner/venues/${venueId}/sources`, { method: "POST", body: form });
      setMessage({ tone: "success", text: "Đã gửi. Hệ thống đang đọc bài, kết quả hiện bên dưới và trong thông báo sau ít giây." });
      setText("");
      setUrl("");
      setFile(null);
      setFormKey((k) => k + 1);
      onSubmitted?.();
    } catch (err) {
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại" });
    } finally {
      setPending(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-3" noValidate>
      {message && <FormMessage tone={message.tone}>{message.text}</FormMessage>}
      <label className="flex flex-col gap-1.5 text-sm">
        <span className="font-medium">Nội dung bài</span>
        <textarea rows={6} maxLength={20000} className={inputClass} value={text} onChange={(e) => setText(e.target.value)} disabled={pending} placeholder="Dán nội dung bài đăng trên fanpage: bảng giá mới, khuyến mãi, lịch nghỉ…" />
      </label>
      <label className="flex flex-col gap-1.5 text-sm">
        <span className="font-medium">Ảnh (bảng giá, poster)</span>
        <input key={formKey} type="file" accept="image/jpeg,image/png,image/webp" className="text-sm" onChange={(e) => setFile(e.target.files?.[0] ?? null)} disabled={pending} />
        {file && formKey === 0 && initial?.file && <span className="text-xs text-zinc-500">Ảnh được chia sẻ: {file.name}</span>}
      </label>
      <label className="flex flex-col gap-1.5 text-sm">
        <span className="font-medium">Đường dẫn bài (không bắt buộc)</span>
        <input type="url" className={inputClass} value={url} onChange={(e) => setUrl(e.target.value)} disabled={pending} placeholder="https://facebook.com/…" />
      </label>
      {linkOnly && (
        <p role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800 dark:border-amber-900 dark:bg-amber-950 dark:text-amber-200">
          Hệ thống không mở được bài trên Facebook. Hãy dán thêm nội dung bài hoặc chụp ảnh bảng giá.
        </p>
      )}
      <div>
        <SubmitButton pending={pending}>Gửi bài</SubmitButton>
      </div>
    </form>
  );
}
