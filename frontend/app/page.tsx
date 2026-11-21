import ApiStatus from "@/components/ui/ApiStatus";

export default function Home() {
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-8 px-6 py-16">
      <header className="flex flex-col gap-3">
        <h1 className="text-3xl font-bold tracking-tight">Music Box Hà Nội</h1>
        <p className="text-zinc-600 dark:text-zinc-400">
          Tìm, so sánh và đặt phòng music box. Mỗi mức giá đều kèm nguồn và ngày xác nhận.
        </p>
      </header>

      <section className="rounded-xl border border-zinc-200 p-5 dark:border-zinc-800">
        <h2 className="mb-3 font-semibold">Trạng thái hệ thống</h2>
        <ApiStatus />
      </section>
    </main>
  );
}
