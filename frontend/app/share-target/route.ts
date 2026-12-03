import { NextResponse } from "next/server";

/**
 * Fallback when the service worker is not active yet: keeps the text and link
 * (files cannot be carried over a redirect) and opens the share page.
 */
export async function POST(request: Request) {
  const form = await request.formData().catch(() => null);
  const pick = (k: string) => (typeof form?.get(k) === "string" ? String(form?.get(k)).trim() : "");
  const text = [pick("title"), pick("text")].filter(Boolean).join("\n");
  const target = new URL("/owner/share", request.url);
  if (text) target.searchParams.set("text", text.slice(0, 4000));
  if (pick("url")) target.searchParams.set("url", pick("url"));
  if (form?.get("file") instanceof File) target.searchParams.set("lostFile", "1");
  return NextResponse.redirect(target, 303);
}
