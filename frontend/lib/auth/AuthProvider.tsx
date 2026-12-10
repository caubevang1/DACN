"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { ApiError, apiBlob, apiRequest } from "@/lib/api/client";
import type { AuthResponse, User } from "@/lib/types/auth";
import { currentPushSubscription, subscriptionPath } from "@/lib/push";

type Status = "loading" | "authenticated" | "anonymous";

type RegisterInput = { email: string; password: string; displayName: string; phone?: string };

type AuthContextValue = {
  status: Status;
  user: User | null;
  login: (email: string, password: string) => Promise<User>;
  register: (input: RegisterInput) => Promise<User>;
  logout: () => Promise<void>;
  /** Signs out every device of the account, this one included. */
  logoutEverywhere: () => Promise<void>;
  /** Authenticated API call; refreshes an expired access token once and retries. */
  authRequest: <T>(path: string, options?: Parameters<typeof apiRequest>[1]) => Promise<T>;
  /** Downloads an authenticated file (source image) as a Blob. */
  authBlob: (path: string) => Promise<Blob>;
  setUser: (user: User) => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

/** Keeps the access token in memory only (no localStorage). The refresh token is an HttpOnly cookie, so a reload restores the session via /auth/refresh. */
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

  /** Refreshes the access token; concurrent callers share one request. */
  const refresh = useCallback((): Promise<string | null> => {
    if (!refreshing.current) {
      refreshing.current = (async () => {
        try {
          return applySessionToken(await callRefresh());
        } catch (e) {
          // another tab just rotated the token and replaced the cookie: retry once
          if (e instanceof ApiError && e.code === "REFRESH_TOKEN_ROTATED") {
            await new Promise((r) => setTimeout(r, 300));
            try {
              return applySessionToken(await callRefresh());
            } catch {
              /* fall through to the common handling */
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
    async (input: RegisterInput) => applySession(await apiRequest<AuthResponse>("/auth/register", { method: "POST", body: input })),
    [applySession],
  );

  /** A shared browser must stop receiving this account's notifications. */
  const dropPush = useCallback(async () => {
    const sub = await currentPushSubscription().catch(() => null);
    if (sub && tokenRef.current) {
      await apiRequest<void>(subscriptionPath(sub), { method: "DELETE", accessToken: tokenRef.current }).catch(() => {});
      await sub.unsubscribe().catch(() => false);
    }
  }, []);

  const logout = useCallback(async () => {
    try {
      await dropPush();
      await apiRequest<void>("/auth/logout", { method: "POST" });
    } finally {
      clearSession();
    }
  }, [clearSession, dropPush]);

  const logoutEverywhere = useCallback(async () => {
    const token = tokenRef.current ?? (await refresh());
    if (!token) throw new ApiError(401, "UNAUTHENTICATED", "Bạn cần đăng nhập để thực hiện thao tác này");
    await dropPush();
    await apiRequest<void>("/auth/logout-all", { method: "POST", accessToken: token });
    clearSession();
  }, [clearSession, dropPush, refresh]);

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
    () => ({ status, user, login, register, logout, logoutEverywhere, authRequest, authBlob, setUser }),
    [status, user, login, register, logout, logoutEverywhere, authRequest, authBlob],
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
