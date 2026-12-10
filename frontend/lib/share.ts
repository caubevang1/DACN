import { toast } from "sonner";

/** Shares a page with the system sheet, or copies its link when there is none (desktop). */
export async function sharePage(title: string, path: string): Promise<void> {
  const url = new URL(path, window.location.origin).toString();
  if (navigator.share) {
    try {
      await navigator.share({ title, url });
    } catch {
      // closed by the user
    }
    return;
  }
  try {
    await navigator.clipboard.writeText(url);
    toast.success("Đã chép liên kết");
  } catch {
    toast.error("Không chép được liên kết. Hãy chép từ thanh địa chỉ.");
  }
}
