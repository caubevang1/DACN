import type { NextConfig } from "next";

// Địa chỉ API Server (Spring Boot, profile api). Trình duyệt chỉ gọi /api/... trên cùng origin,
// Next.js chuyển tiếp sang backend nên không cần cấu hình CORS.
const backendUrl = process.env.BACKEND_URL ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
};

export default nextConfig;
