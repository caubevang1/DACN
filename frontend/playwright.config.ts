import { defineConfig } from "@playwright/test";

// The Maven test sets the disposable backend URL. Never silently use the developer's API.
if (!process.env.E2E_DAY || !process.env.E2E_VENUE || !process.env.BACKEND_URL) {
  throw new Error("Run the BrowserE2eIT test in backend to start the isolated E2E environment.");
}

const staging = ".next/e2e-app-" + process.pid;
const baseURL = "http://127.0.0.1:3197";

export default defineConfig({
  testDir: "./e2e",
  workers: 1,
  reporter: "list",
  timeout: 120_000,
  expect: { timeout: 20_000 },
  use: {
    baseURL,
    browserName: "chromium",
    channel: "chromium",
    timezoneId: "Asia/Ho_Chi_Minh",
    viewport: { width: 1440, height: 940 },
    screenshot: "only-on-failure",
  },
  webServer: {
    command: "node e2e/stage.mjs " + staging + " && node node_modules/next/dist/bin/next dev " + staging + " --hostname 127.0.0.1 --port 3197",
    url: baseURL + "/api/health",
    reuseExistingServer: false,
    timeout: 120_000,
    env: { BACKEND_URL: process.env.BACKEND_URL, NEXT_TELEMETRY_DISABLED: "1" },
  },
});
