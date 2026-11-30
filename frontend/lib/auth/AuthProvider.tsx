"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { ApiError, apiBlob, apiRequest } from "@/lib/api/client";
import type { AuthResponse, User } from "@/lib/types/auth";

type Status = "loading" | "authenticated" | "anonymous";

type RegisterInput = { email: string; password: string; displayName: string; phone?: string };

type AuthContextValue = {
  status: Status;
  user: User | null;
  login: (email: string, password: string) => Promise<User>;
  register: (input: RegisterInput) => Promise<User>;
  logout: () => Promise<void>;
  /** Gọi API cần đăng nhập; access token hết hạn thì tự làm mới một lần rồi gọi lại. */
  authRequest: <T>(path: string, options?: Parameters<typeof apiRequest>[1]) => Promise<T>;
  /** Tải tệp cần đăng nhập (ảnh nguồn) thành Blob. */
  authBlob: (path: string) => Promise<Blob>;
  setUser: (user: User) => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

/**
 * Giữ access token trong bộ nhớ (không lưu localStorage).
 * Refresh token nằm trong cookie HttpOnly, nên tải lại trang chỉ cần gọi /auth/refresh để khôi phục phiên.
 */
export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [status, setStatus] = useState<Status>("loading");
  const [user, setUser] = useState<User | null>(null);
  const tokenRef = useRef<string | null>(null);
  const refreshing = useRef<Promise<string | null> | null>(null);

  const applySession = useCallback((res: AuthResponse) => {
    tokenRef.current = res.accessToken;
    setUser(res.user);
    setStatus("authenticated");
    return res.user;
  }, []);

  const clearSession = useCallback(() => {
    tokenRef.current = null;
    setUser(null);
    setStatus("anonymous");
  }, []);

  /** Làm mới access token; nhiều lời gọi cùng lúc dùng chung một yêu cầu. */
  const refresh = useCallback((): Promise<string | null> => {
    if (!refreshing.current) {
      refreshing.current = (async () => {
        try {
          return applySessionToken(await callRefresh());
        } catch (e) {
          // tab khác vừa làm mới token: cookie đã được thay, thử lại một lần
          if (e instanceof ApiError && e.code === "REFRESH_TOKEN_ROTATED") {
            await new Promise((r) => setTimeout(r, 300));
            try {
              return applySessionToken(await callRefresh());
            } catch {
              /* rơi xuống xử lý chung */
            }
          }
          clearSession();
          return null;
        } finally {
          refreshing.current = null;
        }
      })();
    }
    return refreshing.current;

    function applySessionToken(res: AuthResponse) {
      applySession(res);
      return res.accessToken;
    }
  }, [applySession, clearSession]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const login = useCallback(
    async (email: string, password: string) =>
      applySession(await apiRequest<AuthResponse>("/auth/login", { method: "POST", body: { email, password } })),
    [applySession],
  );

  const register = useCallback(
    async (input: RegisterInput) =>
      applySession(await apiRequest<AuthResponse>("/auth/register", { method: "POST", body: input })),
    [applySession],
  );

  const logout = useCallback(async () => {
    try {
      await apiRequest<void>("/auth/logout", { method: "POST" });
    } finally {
      clearSession();
    }
  }, [clearSession]);

  const authRequest = useCallback(
    async <T,>(path: string, options: Parameters<typeof apiRequest>[1] = {}): Promise<T> => {
      const token = tokenRef.current ?? (await refresh());
      if (!token) throw new ApiError(401, "UNAUTHENTICATED", "Bạn cần đăng nhập để thực hiện thao tác này");
      try {
        return await apiRequest<T>(path, { ...options, accessToken: token });
      } catch (e) {
        if (!(e instanceof ApiError) || e.status !== 401) throw e;
        const renewed = await refresh();
        if (!renewed) throw e;
        return apiRequest<T>(path, { ...options, accessToken: renewed });
      }
    },
    [refresh],
  );

  const authBlob = useCallback(
    async (path: string): Promise<Blob> => {
      const token = tokenRef.current ?? (await refresh());
      if (!token) throw new ApiError(401, "UNAUTHENTICATED", "Bạn cần đăng nhập để thực hiện thao tác này");
      try {
        return await apiBlob(path, token);
      } catch (e) {
        if (!(e instanceof ApiError) || e.status !== 401) throw e;
        const renewed = await refresh();
        if (!renewed) throw e;
        return apiBlob(path, renewed);
      }
    },
    [refresh],
  );

  const value = useMemo<AuthContextValue>(
    () => ({ status, user, login, register, logout, authRequest, authBlob, setUser }),
    [status, user, login, register, logout, authRequest, authBlob],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

function callRefresh() {
  return apiRequest<AuthResponse>("/auth/refresh", { method: "POST" });
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth phải dùng bên trong AuthProvider");
  return ctx;
}
