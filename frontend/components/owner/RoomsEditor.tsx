"use client";

import { useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import type { RoomTypeView, RoomView } from "@/lib/types/owner";

const cell = "rounded border border-zinc-300 bg-transparent px-2 py-1 text-sm dark:border-zinc-700";

type TypeRow = { id: number | null; name: string; minCapacity: number; maxCapacity: number; inUse: boolean };
type RoomRow = { id: number | null; name: string; roomType: string; active: boolean; hasBookings: boolean };
export type RoomsBody = {
  roomTypes: { id: number | null; name: string; minCapacity: number; maxCapacity: number }[];
  rooms: { id: number | null; name: string; roomType: string; active: boolean }[];
};

/** Room types (capacity) and the bookable rooms of each type. */
export default function RoomsEditor({
  roomTypes,
  rooms,
  onSave,
}: {
  roomTypes: RoomTypeView[];
  rooms: RoomView[];
  onSave: (body: RoomsBody) => Promise<void>;
}) {
  const [types, setTypes] = useState<TypeRow[]>(roomTypes);
  const [list, setList] = useState<RoomRow[]>(rooms);
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string } | null>(null);

  const setType = (i: number, patch: Partial<TypeRow>) => setTypes(types.map((t, j) => (j === i ? { ...t, ...patch } : t)));
  const setRoom = (i: number, patch: Partial<RoomRow>) => setList(list.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  async function save() {
    setPending(true);
    setMessage(null);
    try {
      await onSave({
        roomTypes: types.map(({ id, name, minCapacity, maxCapacity }) => ({ id, name, minCapacity, maxCapacity })),
        rooms: list.map(({ id, name, roomType, active }) => ({ id, name, roomType, active })),
      });
      setMessage({ tone: "success", text: "Đã lưu phòng." });
    } catch (err) {
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Lưu thất bại" });
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="flex flex-col gap-4 text-sm">
      {message && <FormMessage tone={message.tone}>{message.text}</FormMessage>}
      <div>
        <h3 className="mb-2 font-semibold">Loại phòng</h3>
        <table className="w-full">
          <thead className="text-left text-xs text-zinc-500">
            <tr>
              <th className="py-1 font-medium">Tên</th>
              <th className="py-1 font-medium">Tối thiểu</th>
              <th className="py-1 font-medium">Tối đa (người)</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {types.map((t, i) => (
              <tr key={t.id ?? `new-${i}`}>
                <td className="py-1 pr-2">
                  <input className={`${cell} w-full`} value={t.name} onChange={(e) => setType(i, { name: e.target.value })} aria-label="Tên loại phòng" disabled={pending} />
                </td>
                <td className="py-1 pr-2">
                  <input type="number" min={1} max={50} className={`${cell} w-20`} value={t.minCapacity} onChange={(e) => setType(i, { minCapacity: Number(e.target.value) })} aria-label="Tối thiểu" disabled={pending} />
                </td>
                <td className="py-1 pr-2">
                  <input type="number" min={1} max={50} className={`${cell} w-20`} value={t.maxCapacity} onChange={(e) => setType(i, { maxCapacity: Number(e.target.value) })} aria-label="Tối đa" disabled={pending} />
                </td>
                <td className="py-1 text-right">
                  <button
                    type="button"
                    className="text-zinc-500 underline disabled:no-underline disabled:opacity-50"
                    title={t.inUse ? "Đang có trong bảng giá hoặc có phòng" : undefined}
                    onClick={() => setTypes(types.filter((_, j) => j !== i))}
                    disabled={pending}
                  >
                    Xóa
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <button type="button" className="mt-1 underline" onClick={() => setTypes([...types, { id: null, name: "", minCapacity: 1, maxCapacity: 4, inUse: false }])} disabled={pending}>
          + Thêm loại phòng
        </button>
      </div>

      <div>
        <h3 className="mb-2 font-semibold">Phòng</h3>
        <table className="w-full">
          <thead className="text-left text-xs text-zinc-500">
            <tr>
              <th className="py-1 font-medium">Tên phòng</th>
              <th className="py-1 font-medium">Loại</th>
              <th className="py-1 font-medium">Nhận khách</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {list.map((r, i) => (
              <tr key={r.id ?? `new-${i}`}>
                <td className="py-1 pr-2">
                  <input className={`${cell} w-full`} value={r.name} onChange={(e) => setRoom(i, { name: e.target.value })} aria-label="Tên phòng" disabled={pending} />
                </td>
                <td className="py-1 pr-2">
                  <select className={cell} value={r.roomType} onChange={(e) => setRoom(i, { roomType: e.target.value })} aria-label="Loại phòng" disabled={pending}>
                    <option value="">Chọn loại</option>
                    {types.filter((t) => t.name.trim()).map((t, j) => (
                      <option key={j} value={t.name}>
                        {t.name}
                      </option>
                    ))}
                  </select>
                </td>
                <td className="py-1 pr-2">
                  <input type="checkbox" checked={r.active} onChange={(e) => setRoom(i, { active: e.target.checked })} aria-label="Nhận khách" disabled={pending} />
                </td>
                <td className="py-1 text-right">
                  {r.hasBookings ? (
                    <span className="text-xs text-zinc-500">Có lịch đặt</span>
                  ) : (
                    <button type="button" className="text-zinc-500 underline" onClick={() => setList(list.filter((_, j) => j !== i))} disabled={pending}>
                      Xóa
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <button
          type="button"
          className="mt-1 underline"
          onClick={() => setList([...list, { id: null, name: `Phòng ${list.length + 1}`, roomType: types[0]?.name ?? "", active: true, hasBookings: false }])}
          disabled={pending}
        >
          + Thêm phòng
        </button>
      </div>

      <div>
        <button type="button" onClick={save} disabled={pending} className="rounded-lg bg-zinc-900 px-4 py-2 font-semibold text-white disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900">
          Lưu phòng
        </button>
      </div>
    </div>
  );
}
