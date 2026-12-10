import type { Metadata } from "next";
import AccountHub from "@/components/account/AccountHub";
import { PageContainer } from "@/components/common/PageContainer";

export const metadata: Metadata = { title: "Tài khoản · Music Box Hà Nội" };

export default function AccountPage() {
  return (
    <PageContainer width="detail" className="md:pt-12 md:pb-[72px]">
      <AccountHub />
    </PageContainer>
  );
}
