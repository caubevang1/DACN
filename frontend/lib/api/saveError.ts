import { ApiError } from "@/lib/api/client";

/** A failed save: the message and, for validation errors, the list of problems the server found. */
export type SaveError = { text: string; problems: string[]; fields: Record<string, string> };

export function toSaveError(err: unknown, fallback = "Lưu thất bại, vui lòng thử lại"): SaveError {
  if (!(err instanceof ApiError)) return { text: fallback, problems: [], fields: {} };
  const problems = (err.body as { problems?: string[] } | undefined)?.problems ?? [];
  return { text: err.message, problems, fields: err.fieldErrors };
}
