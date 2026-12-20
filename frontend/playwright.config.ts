import { defineConfig, devices } from '@playwright/test'

// Runs against the full stack: `scripts/test.sh e2e` starts it and raises the rate limits for the run.
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  workers: process.env.E2E_WORKERS ? Number(process.env.E2E_WORKERS) : 2,
  retries: 0,
  forbidOnly: !!process.env.CI,
  reporter: [['line'], ['html', { open: 'never' }], ['junit', { outputFile: 'test-results/e2e.xml' }]],
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.E2E_URL ?? 'http://localhost:8088',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    // Point this at an installed Chromium when `npx playwright install chromium` is not possible.
    launchOptions: { executablePath: process.env.PW_CHROMIUM || undefined },
  },
})
