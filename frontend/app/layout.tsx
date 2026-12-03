import type { Metadata } from "next";
import { Be_Vietnam_Pro } from "next/font/google";
import RegisterServiceWorker from "@/components/layout/RegisterServiceWorker";
import SiteHeader from "@/components/layout/SiteHeader";
import { AuthProvider } from "@/lib/auth/AuthProvider";
import "./globals.css";

const beVietnam = Be_Vietnam_Pro({
  variable: "--font-be-vietnam",
  subsets: ["vietnamese", "latin"],
  weight: ["400", "500", "600", "700"],
});

export const metadata: Metadata = {
  title: "Music Box Hà Nội",
  description: "Tra cứu, so sánh và đặt phòng music box tại Hà Nội",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="vi" className={`${beVietnam.variable} h-full antialiased`}>
      <body className="min-h-full flex flex-col">
        <AuthProvider>
          <SiteHeader />
          {children}
        </AuthProvider>
        <RegisterServiceWorker />
      </body>
    </html>
  );
}
