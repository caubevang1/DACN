"use client";

import { Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { RoomTypeView, RoomView } from "@/lib/types/owner";
import { cn } from "@/lib/utils";

export type TypeRow = { id: number | null; name: string; minCapacity: number; maxCapacity: number; inUse: boolean };
export type RoomRow = { id: number | null; name: string; roomType: string; active: boolean; hasBookings: boolean };
export type RoomsValue = { types: TypeRow[]; rooms: RoomRow[] };

export const roomsValue = (roomTypes: RoomTypeView[], rooms: RoomView[]): RoomsValue => ({ types: roomTypes, rooms });

/** The part of the listing save the server reads. */
export const roomsBody = ({ types, rooms }: RoomsValue) => ({
  roomTypes: types.map(({ id, name, minCapacity, maxCapacity }) => ({ id, name, minCapacity, maxCapacity })),
  rooms: rooms.map(({ id, name, roomType, active }) => ({ id, name, roomType, active })),
});

export function roomsSummary({ types, rooms }: RoomsValue): string {
  if (types.length === 0) return "Chưa có loại phòng nào";
  return `${types.length} loại · ${rooms.length} phòng · ${rooms.filter((r) => r.active).length} đang nhận khách`;
}

type Props = { value: RoomsValue; onChange: (v: RoomsValue) => void; disabled: boolean };

/** Room types (capacity, used by the price list) and the bookable rooms of each type. */
export function RoomsSection({ value, onChange, disabled }: Props) {
  const { types, rooms } = value;

  function setType(i: number, patch: Partial<TypeRow>) {
    const before = types[i].name;
    const nextTypes = types.map((t, j) => (j === i ? { ...t, ...patch } : t));
    // rooms follow their type when it is renamed
    const nextRooms = patch.name != null && before.trim() ? rooms.map((r) => (r.roomType === before ? { ...r, roomType: patch.name! } : r)) : rooms;
    onChange({ types: nextTypes, rooms: nextRooms });
  }
  const setRoom = (i: number, patch: Partial<RoomRow>) => onChange({ types, rooms: rooms.map((r, j) => (j === i ? { ...r, ...patch } : r)) });
  const removeRoom = (i: number) => onChange({ types, rooms: rooms.filter((_, j) => j !== i) });
  const addRoom = (roomType: string) =>
    onChange({ types, rooms: [...rooms, { id: null, name: `Phòng ${rooms.length + 1}`, roomType, active: true, hasBookings: false }] });
  const addType = () => onChange({ types: [...types, { id: null, name: "", minCapacity: 1, maxCapacity: 4, inUse: false }], rooms });

  const named = types.filter((t) => t.name.trim());
  const orphans = rooms.map((r, i) => ({ r, i })).filter(({ r }) => !named.some((t) => t.name === r.roomType));

  return (
    <div className="flex flex-col gap-6">
      {types.length === 0 && <p className="text-text-secondary">Chưa có loại phòng nào. Thêm loại phòng trước, rồi thêm phòng.</p>}
      {types.map((t, ti) => {
        const typeRooms = t.name.trim() ? rooms.map((r, i) => ({ r, i })).filter(({ r }) => r.roomType === t.name) : [];
        return (
          <div key={t.id ?? `new-${ti}`} className="flex flex-col gap-2.5">
            <div className="flex flex-wrap items-center gap-2.5">
              <Input
                className="h-10 w-48 text-[17px] font-semibold"
                value={t.name}
                placeholder="Tên loại phòng"
                onChange={(e) => setType(ti, { name: e.target.value })}
                aria-label="Tên loại phòng"
                disabled={disabled}
              />
              <span className="flex items-center gap-1.5 text-sm text-text-secondary">
                <Input
                  type="number"
                  min={1}
                  max={50}
                  className="h-10 w-16 tabular-nums"
                  value={t.minCapacity}
                  onChange={(e) => setType(ti, { minCapacity: Number(e.target.value) })}
                  aria-label={`${t.name || "Loại phòng"}: số người tối thiểu`}
                  disabled={disabled}
                />
                –
                <Input
                  type="number"
                  min={1}
                  max={50}
                  className="h-10 w-16 tabular-nums"
                  value={t.maxCapacity}
                  onChange={(e) => setType(ti, { maxCapacity: Number(e.target.value) })}
                  aria-label={`${t.name || "Loại phòng"}: số người tối đa`}
                  disabled={disabled}
                />
                người
              </span>
              <RemoveButton
                label={`Xóa loại ${t.name || "phòng"}`}
                blocked={null}
                onClick={() => onChange({ types: types.filter((_, j) => j !== ti), rooms })}
                disabled={disabled}
                className="ml-auto"
              />
            </div>
            {t.name.trim() && (
              <div className="grid gap-2.5 sm:grid-cols-2">
                {typeRooms.map(({ r, i }) => (
                  <RoomTile key={r.id ?? `new-${i}`} room={r} disabled={disabled} onChange={(p) => setRoom(i, p)} onRemove={() => removeRoom(i)} />
                ))}
                <button
                  type="button"
                  onClick={() => addRoom(t.name)}
                  disabled={disabled}
                  className="flex min-h-[54px] cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-dashed border-border-input text-sm text-text-secondary hover:border-foreground hover:text-foreground disabled:opacity-50"
                >
                  <Plus className="size-4" aria-hidden />
                  Thêm phòng
                </button>
              </div>
            )}
          </div>
        );
      })}
      {orphans.length > 0 && (
        <div className="flex flex-col gap-2.5 rounded-xl border border-warning-border bg-warning-soft/60 p-4">
          <p className="text-sm font-medium text-amber-900">Phòng chưa có loại, chọn loại cho từng phòng:</p>
          {orphans.map(({ r, i }) => (
            <div key={r.id ?? `new-${i}`} className="flex flex-wrap items-center gap-2">
              <span className="w-32 truncate text-sm">{r.name}</span>
              <Select value={r.roomType || undefined} onValueChange={(v) => setRoom(i, { roomType: v })} disabled={disabled}>
                <SelectTrigger size="sm" className="w-44 bg-card" aria-label={`Loại của ${r.name}`}>
                  <SelectValue placeholder="Chọn loại" />
                </SelectTrigger>
                <SelectContent>
                  {named.map((t) => (
                    <SelectItem key={t.name} value={t.name}>
                      {t.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {!r.hasBookings && <RemoveButton label={`Xóa ${r.name}`} blocked={null} onClick={() => removeRoom(i)} disabled={disabled} />}
            </div>
          ))}
        </div>
      )}
      <Button type="button" variant="outline" className="self-start rounded-full" disabled={disabled} onClick={addType}>
        <Plus aria-hidden />
        Thêm loại phòng
      </Button>
    </div>
  );
}

type TileProps = { room: RoomRow; disabled: boolean; onChange: (patch: Partial<RoomRow>) => void; onRemove: () => void };

function RoomTile({ room: r, disabled, onChange, onRemove }: TileProps) {
  return (
    <div className={cn("flex items-center gap-2 rounded-xl border border-border-soft py-2 pr-3 pl-2", !r.active && "bg-muted/60")}>
      <Input
        className={cn("h-9 min-w-0 flex-1 border-transparent px-2 shadow-none hover:border-border-input", !r.active && "text-text-secondary")}
        value={r.name}
        onChange={(e) => onChange({ name: e.target.value })}
        aria-label="Tên phòng"
        disabled={disabled}
      />
      <label className="flex shrink-0 items-center gap-2 text-sm text-text-secondary">
        {r.active ? "Nhận khách" : "Tạm nghỉ"}
        <Switch checked={r.active} onCheckedChange={(c) => onChange({ active: c })} disabled={disabled} aria-label={`${r.name} nhận khách`} />
      </label>
      <RemoveButton
        label={`Xóa ${r.name}`}
        blocked={r.hasBookings ? "Phòng đã có lịch đặt, tắt nhận khách thay vì xóa" : null}
        onClick={onRemove}
        disabled={disabled}
      />
    </div>
  );
}

type RemoveProps = { label: string; blocked: string | null; onClick: () => void; disabled: boolean; className?: string };

/** Trash button; when {@code blocked} it stays visible but explains why it cannot be used. */
function RemoveButton({ label, blocked, onClick, disabled, className }: RemoveProps) {
  const button = (
    <Button
      type="button"
      variant="ghost"
      size="icon-sm"
      className={className}
      onClick={blocked ? undefined : onClick}
      disabled={disabled}
      aria-disabled={blocked ? true : undefined}
      aria-label={blocked ? `${label}: ${blocked}` : label}
    >
      <Trash2 className={blocked ? "opacity-40" : undefined} aria-hidden />
    </Button>
  );
  if (!blocked) return button;
  return (
    <Tooltip>
      <TooltipTrigger asChild>{button}</TooltipTrigger>
      <TooltipContent>{blocked}</TooltipContent>
    </Tooltip>
  );
}
