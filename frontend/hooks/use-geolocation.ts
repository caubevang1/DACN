"use client";

import { useCallback, useState } from "react";

export type Position = { lat: string; lng: string };

/** Browser position on request; the error is a message ready to show. */
export function useGeolocation() {
  const [locating, setLocating] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const locate = useCallback(
    () =>
      new Promise<Position | null>((resolve) => {
        if (!navigator.geolocation) {
          setError("Trình duyệt không hỗ trợ định vị.");
          resolve(null);
          return;
        }
        setLocating(true);
        setError(null);
        navigator.geolocation.getCurrentPosition(
          (pos) => {
            setLocating(false);
            resolve({ lat: pos.coords.latitude.toFixed(5), lng: pos.coords.longitude.toFixed(5) });
          },
          () => {
            setLocating(false);
            setError("Không lấy được vị trí. Hãy cho phép truy cập vị trí rồi thử lại.");
            resolve(null);
          },
          { enableHighAccuracy: false, timeout: 10000, maximumAge: 60000 },
        );
      }),
    [],
  );

  return { locate, locating, error, clearError: useCallback(() => setError(null), []) };
}
