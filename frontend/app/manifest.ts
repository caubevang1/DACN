import type { MetadataRoute } from "next";

/** Installable app; on Android the installed app shows up in the share sheet (Web Share Target). */
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "Music Box Hà Nội",
    short_name: "Music Box",
    description: "Tra cứu giá, giờ mở cửa và đặt phòng music box ở Hà Nội",
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: "#ffffff",
    theme_color: "#18181b",
    lang: "vi",
    icons: [
      { src: "/pwa/icon-192", sizes: "192x192", type: "image/png" },
      { src: "/pwa/icon-512", sizes: "512x512", type: "image/png" },
      { src: "/pwa/icon-512", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
    // POST so images can be shared; public/sw.js handles it, app/share-target/route.ts is the fallback
    share_target: {
      action: "/share-target",
      method: "POST",
      enctype: "multipart/form-data",
      params: {
        title: "title",
        text: "text",
        url: "url",
        files: [{ name: "file", accept: ["image/*"] }],
      },
    },
  };
}
