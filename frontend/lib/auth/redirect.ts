/** Trang quay về sau khi đăng nhập (?next=/duong-dan). Chỉ nhận đường dẫn nội bộ để tránh chuyển hướng ra ngoài. */
export function nextPathFromLocation(fallback = "/"): string {
  if (typeof window === "undefined") return fallback;
  const next = new URLSearchParams(window.location.search).get("next");
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/\\")) return fallback;
  return next;
}
