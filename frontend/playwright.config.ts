import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests',
  workers: 1,
  timeout: 60_000,
  expect: { timeout: 9000 },
  use: {
    baseURL: process.env.MOCKROUND_WEB_ORIGIN || 'http://127.0.0.1:5173',
    browserName: 'chromium',
    channel: process.env.PW_CHANNEL || 'chrome',
    viewport: { width: 1366, height: 850 },
    reducedMotion: 'reduce',
    screenshot: 'only-on-failure',
    trace: 'off'
  }
})
