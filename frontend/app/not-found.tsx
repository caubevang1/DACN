import Link from "next/link";

export default function NotFound() {
  return (
    <main className="mx-auto flex w-full max-w-xl flex-1 flex-col items-center justify-center gap-4 px-6 py-24 text-center">
      <p className="text-sm font-semibold text-zinc-500">404</p>
      <h1 className="text-2xl font-bold tracking-tight">Không tìm thấy trang</h1>
      <p className="text-zinc-600 dark:text-zinc-400">
        Quán có thể đã ngừng hiển thị hoặc đường dẫn không đúng.
      </p>
      <Link href="/" className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white dark:bg-zinc-100 dark:text-zinc-900">
        Về trang tìm quán
      </Link>
    </main>
  );
}
