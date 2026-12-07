import type { PriceList } from "@/lib/types/venue";
import { formatDate, formatDays, formatPrice, formatTimeRange, fromFanpage } from "@/lib/venue/format";

const ORIGIN_LABEL: Record<PriceList["origin"], string> = {
  AI: "Hệ thống đọc từ nguồn, quản trị viên đã duyệt",
  OWNER: "Chủ quán đăng",
  OWNER_CONFIRMED: "Chủ quán xác nhận",
  ADMIN: "Quản trị viên nhập",
};

const SOURCE_LABEL: Record<string, string> = {
  POST: "Bài đăng fanpage",
  IMAGE: "Ảnh bảng giá",
  GOOGLE_MAPS: "Google Maps",
  OWNER: "Chủ quán gửi",
  ADMIN: "Quản trị viên",
};

/** Price table by room type, always with source and confirmation date. */
export default function PriceTable({ priceList }: { priceList: PriceList }) {
  const { source } = priceList;
  const fanpage = priceList.origin === "AI" && fromFanpage(source?.channel);
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span>
          Xác nhận ngày <strong>{formatDate(priceList.confirmedAt)}</strong>
        </span>
        <span className="text-zinc-400">·</span>
        {fanpage ? (
          <span className="rounded-full bg-sky-100 px-2 py-0.5 text-xs font-medium text-sky-800 dark:bg-sky-950 dark:text-sky-300">
            Từ fanpage · chưa được quán xác nhận
          </span>
        ) : (
          <span className="text-zinc-600 dark:text-zinc-400">{ORIGIN_LABEL[priceList.origin]}</span>
        )}
        {priceList.stale && (
          <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-800 dark:bg-amber-950 dark:text-amber-300">
            Có thể đã thay đổi
          </span>
        )}
      </div>

      {priceList.groups.map((g) => (
        <div key={g.roomTypeId} className="overflow-hidden rounded-xl border border-zinc-200 dark:border-zinc-800">
          <div className="flex items-baseline justify-between bg-zinc-50 px-4 py-2 dark:bg-zinc-900">
            <h3 className="font-semibold">{g.roomType}</h3>
            <span className="text-sm text-zinc-500">
              {g.minCapacity === g.maxCapacity ? g.maxCapacity : `${g.minCapacity}–${g.maxCapacity}`} người
            </span>
          </div>
          <table className="w-full text-sm">
            <thead className="sr-only">
              <tr>
                <th>Ngày</th>
                <th>Khung giờ</th>
                <th>Giá mỗi giờ</th>
              </tr>
            </thead>
            <tbody>
              {g.rules.map((r, i) => (
                <tr key={i} className="border-t border-zinc-100 dark:border-zinc-800">
                  <td className="px-4 py-2 text-zinc-600 dark:text-zinc-400">{formatDays(r.days)}</td>
                  <td className="px-4 py-2">
                    {formatTimeRange(r.start, r.end)}
                    {r.end <= r.start && <span className="text-zinc-500"> (qua đêm)</span>}
                  </td>
                  <td className="px-4 py-2 text-right font-semibold">
                    {formatPrice(r.pricePerHour)}/giờ
                    {r.unitGuessed && (
                      <span className="ml-1 text-xs font-normal text-amber-700" title="Nguồn chỉ ghi số, đơn vị được suy đoán">
                        (đơn vị suy đoán)
                      </span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ))}

      <p className="text-sm text-zinc-600 dark:text-zinc-400">
        Nguồn: {source ? SOURCE_LABEL[source.kind] ?? source.kind : "không rõ"}
        {source?.postedAt && <> · đăng ngày {formatDate(source.postedAt)}</>}
        {source?.url && (
          <>
            {" · "}
            <a href={source.url} target="_blank" rel="noopener noreferrer nofollow" className="underline">
              {fanpage ? "xem bài gốc" : "xem nguồn"}
            </a>
          </>
        )}
        {" · "}áp dụng từ {formatDate(priceList.effectiveFrom)}
      </p>
    </div>
  );
}
