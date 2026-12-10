import Link from "next/link";

export default function NotFound() {
  return (
    <main className="mx-auto flex w-full max-w-[1120px] flex-1 items-center gap-16 px-5 py-12 md:px-12 md:py-[72px]">
      <div className="flex flex-1 flex-col gap-4">
        <span className="text-[88px] leading-none font-bold tracking-[-.04em] md:text-[120px]">Ối!</span>
        <h1 className="text-[28px] leading-[34px] font-semibold tracking-[-.01em]">Không tìm thấy trang</h1>
        <p className="max-w-[420px] text-[15px] text-text-secondary">
          Bài hát này không có trong danh sách. Đường dẫn có thể đã sai, hoặc quán đã được gỡ khỏi Music Box Hà Nội.
        </p>
        <span className="text-xs text-text-secondary">Mã lỗi: 404</span>
        <div className="mt-2 flex flex-col gap-2.5">
          <span className="text-sm">Thử một trong các trang này:</span>
          {[
            ["/", "Về trang tìm quán"],
            ["/map", "Xem quán trên bản đồ"],
            ["/booking", "Đơn của tôi"],
          ].map(([href, label]) => (
            <Link key={href} href={href} className="self-start font-semibold underline underline-offset-2 hover:text-primary">
              {label}
            </Link>
          ))}
        </div>
      </div>
      <BrokenStaff />
    </main>
  );
}

/** A five-line staff whose lines break in the middle, with a note falling off. */
function BrokenStaff() {
  return (
    <svg
      viewBox="0 0 420 300"
      className="hidden w-[420px] shrink-0 text-foreground md:block"
      aria-hidden
      fill="none"
      stroke="currentColor"
      strokeLinecap="round"
    >
      {[0, 1, 2, 3, 4].map((i) => {
        const y = 90 + i * 22;
        return (
          <g key={i} strokeWidth={2}>
            <path d={`M20 ${y} H190`} />
            <path d={`M232 ${y + 14 + i * 3} L400 ${y + 34 + i * 6}`} className="text-zinc-300" stroke="currentColor" />
          </g>
        );
      })}
      <path d="M190 80 l14 14 -10 10 16 14 -12 12 14 16 -10 12" strokeWidth={2} className="text-zinc-400" stroke="currentColor" />
      <g fill="currentColor" stroke="none">
        <ellipse cx="96" cy="156" rx="15" ry="11" transform="rotate(-20 96 156)" />
        <ellipse cx="146" cy="134" rx="15" ry="11" transform="rotate(-20 146 134)" />
      </g>
      <path d="M110 152 V70 L160 56 V130" strokeWidth={4} />
      <path d="M110 84 L160 70" strokeWidth={8} />
      <g transform="rotate(28 320 230)">
        <ellipse cx="320" cy="250" rx="15" ry="11" fill="#7c3aed" stroke="none" transform="rotate(-20 320 250)" />
        <path d="M334 246 V176" strokeWidth={4} stroke="#7c3aed" />
        <path d="M334 176 q20 10 12 34" strokeWidth={4} stroke="#7c3aed" />
      </g>
    </svg>
  );
}
