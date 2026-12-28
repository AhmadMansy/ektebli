import { defineConfig } from "@playwright/test";

export default defineConfig({
  testMatch: "tests/**/*.spec.ts",
  timeout: 30_000,
  fullyParallel: true,
  workers: 4,
  use: {
    channel: "chromium",
    baseURL: "http://localhost:4386",
    viewport: { width: 393, height: 852 },
    deviceScaleFactor: 2,
  },
  webServer: {
    command: "pnpm vite preview --port 4386 --strictPort",
    port: 4386,
    reuseExistingServer: false,
  },
});
