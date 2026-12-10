import type { Metadata } from "next";
import { PageContainer } from "@/components/common/PageContainer";
import { PageHeader } from "@/components/common/PageHeader";
import SavedVenues from "@/components/venue/SavedVenues";

export const metadata: Metadata = { title: "Quán đã lưu · Music Box Hà Nội" };

export default function SavedPage() {
  return (
    <PageContainer>
      <PageHeader title="Quán đã lưu" />
      <SavedVenues />
    </PageContainer>
  );
}
