import type { Metadata } from "next";
import AccountProfile from "@/components/account/AccountProfile";
import { PageContainer } from "@/components/common/PageContainer";

export const metadata: Metadata = { title: "Thông tin cá nhân · Music Box Hà Nội" };

export default function AccountProfilePage() {
  return (
    <PageContainer width="detail" className="md:pb-[72px]">
      <AccountProfile />
    </PageContainer>
  );
}
