/**
 * Gọi API Server qua đường dẫn /api (Next.js chuyển tiếp sang backend).
 * Lỗi trả về dạng ProblemDetail: { status, detail, code, errors? }.
 */

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    /** Lỗi theo từng trường khi dữ liệu không hợp lệ */
    readonly fieldErrors: Record<string, string> = {},
    /** Nội dung phản hồi lỗi gốc, ví dụ báo cáo nhập CSV */
    readonly body?: unknown,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

type RequestOptions = {
  method?: "GET" | "POST" | "PATCH" | "PUT" | "DELETE";
  body?: unknown;
  accessToken?: string | null;
  signal?: AbortSignal;
};

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  // FormData (tải tệp): để trình duyệt tự đặt Content-Type multipart kèm boundary
  const isForm = options.body instanceof FormData;
  if (options.body !== undefined && !isForm) headers["Content-Type"] = "application/json";
  if (options.accessToken) headers.Authorization = `Bearer ${options.accessToken}`;

  let res: Response;
  try {
    res = await fetch(`/api${path}`, {
      method: options.method ?? "GET",
      headers,
      body: options.body === undefined ? undefined : isForm ? (options.body as FormData) : JSON.stringify(options.body),
      credentials: "same-origin",
      cache: "no-store",
      signal: options.signal,
    });
  } catch {
    throw new ApiError(0, "NETWORK_ERROR", "Không kết nối được máy chủ, vui lòng thử lại");
  }

  if (res.status === 204) return undefined as T;

  const text = await res.text();
  const data = text ? safeParse(text) : undefined;

  if (!res.ok) {
    const problem = (data ?? {}) as { code?: string; detail?: string; errors?: Record<string, string> };
    throw new ApiError(
      res.status,
      problem.code ?? "HTTP_" + res.status,
      problem.detail ?? "Đã có lỗi xảy ra, vui lòng thử lại",
      problem.errors && !Array.isArray(problem.errors) ? problem.errors : {},
      data,
    );
  }
  return data as T;
}

/** Tải tệp nhị phân (ảnh) từ API cần đăng nhập. */
export async function apiBlob(path: string, accessToken: string): Promise<Blob> {
  let res: Response;
  try {
    res = await fetch(`/api${path}`, {
      headers: { Authorization: `Bearer ${accessToken}` },
      credentials: "same-origin",
      cache: "no-store",
    });
  } catch {
    throw new ApiError(0, "NETWORK_ERROR", "Không kết nối được máy chủ, vui lòng thử lại");
  }
  if (!res.ok) {
    const problem = (safeParse(await res.text()) ?? {}) as { code?: string; detail?: string };
    throw new ApiError(res.status, problem.code ?? "HTTP_" + res.status, problem.detail ?? "Không tải được tệp");
  }
  return res.blob();
}

function safeParse(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
}
