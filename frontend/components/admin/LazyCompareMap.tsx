"use client";

import dynamic from "next/dynamic";

const LazyCompareMap = dynamic(() => import("./CompareMap"), {
  ssr: false,
  loading: () => <div className="h-full w-full animate-pulse bg-zinc-100 dark:bg-zinc-900" aria-label="Đang tải bản đồ" />,
});

export default LazyCompareMap;
