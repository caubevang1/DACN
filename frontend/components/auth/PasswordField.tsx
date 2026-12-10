"use client";

import { useState } from "react";
import { FormField } from "@/components/common/Field";
import { cn } from "@/lib/utils";

type Props = Omit<React.ComponentProps<typeof FormField>, "type" | "addon"> & {
  /** show a four-step strength bar under the field (new passwords) */
  meter?: boolean;
};

/** 0–4: length 8+, length 12+, letters and digits, mixed case or a symbol. A hint, not a rule. */
export function passwordScore(pw: string): number {
  if (!pw) return 0;
  let score = pw.length >= 8 ? 1 : 0;
  if (pw.length >= 12) score++;
  if (/[a-z]/i.test(pw) && /\d/.test(pw)) score++;
  if ((/[a-z]/.test(pw) && /[A-Z]/.test(pw)) || /[^a-z0-9]/i.test(pw)) score++;
  return score;
}

const LEVEL = [
  { text: "Quá ngắn", bar: "bg-destructive" },
  { text: "Yếu", bar: "bg-destructive" },
  { text: "Tạm được", bar: "bg-warning-dot" },
  { text: "Khá mạnh", bar: "bg-success-dot" },
  { text: "Mạnh", bar: "bg-success-dot" },
];

/** Password input with a show/hide toggle. */
export default function PasswordField({ meter, onChange, hint, ...props }: Props) {
  const [visible, setVisible] = useState(false);
  const [value, setValue] = useState("");
  const score = passwordScore(value);

  return (
    <FormField
      {...props}
      type={visible ? "text" : "password"}
      className={props.className}
      onChange={(e) => {
        setValue(e.target.value);
        onChange?.(e);
      }}
      hint={
        meter && value ? (
          <span className="flex flex-col gap-1.5">
            <span className="flex gap-1" aria-hidden>
              {[1, 2, 3, 4].map((i) => (
                <span key={i} className={cn("h-1 flex-1 rounded-full", i <= score ? LEVEL[score].bar : "bg-zinc-200")} />
              ))}
            </span>
            <span>
              Độ mạnh mật khẩu: {LEVEL[score].text.toLowerCase()}
              {hint && <> · {hint}</>}
            </span>
          </span>
        ) : (
          hint
        )
      }
      addon={
        <button
          type="button"
          onClick={() => setVisible((v) => !v)}
          aria-label={visible ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
          aria-pressed={visible}
          className="cursor-pointer px-2 text-sm font-semibold underline underline-offset-2"
        >
          {visible ? "Ẩn" : "Hiện"}
        </button>
      }
    />
  );
}
