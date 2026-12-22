import { expect, test } from '@playwright/test'
import { resolve, join } from 'node:path'
import { register } from './student-helpers'

// Pass a synthetic Chinese WAV file (under 10 s, mentions 软件测试). Never use a physical microphone in CI.
const sample = process.env.MOCKROUND_SYNTHETIC_WAV
test.skip(!sample || process.env.MOCKROUND_TEST_LIVE !== 'true', '需显式提供合成回答并启用真实模型')
test.use({
  launchOptions: {
    args: [
      '--use-fake-device-for-media-stream',
      '--use-fake-ui-for-media-stream',
      '--autoplay-policy=no-user-gesture-required',
      '--use-file-for-fake-audio-capture=' + resolve(sample || 'unused.wav') + '%noloop'
    ]
  }
})
test('自我介绍陪练可播报、转写、核对和回看语音回答', async ({ page }) => {
  test.setTimeout(120000)
  await register(page)
  await page.getByRole('button', { name: '软件测试', exact: true }).click()
  await page.getByRole('link', { name: /自我介绍/ }).click()
  await page.getByLabel('每题追问上限').selectOption('0')
  let broadcasts = 0
  page.on('request', (r) => {
    if (r.url().endsWith('/api/speech/speak')) broadcasts++
  })
  const audio = page.waitForResponse('**/api/speech/speak')
  await page.getByRole('button', { name: '开始语音陪练' }).click()
  expect((await audio).status()).toBe(200)
  await expect(page.getByRole('button', { name: '开始回答' })).toBeVisible({ timeout: 25000 })
  await expect(page.getByRole('alert')).toHaveCount(0)
  await page.getByRole('button', { name: '开始回答' }).click()
  await page.getByRole('button', { name: /结束回答 · 10s/ }).click({ timeout: 18000 })
  const draft = page.getByLabel(/核对转写/)
  await expect(draft).toHaveValue(/软件测试/, { timeout: 32000 })
  if (process.env.MOCKROUND_CAPTURE_DIR)
    await page.screenshot({
      path: join(process.env.MOCKROUND_CAPTURE_DIR, '10-语音转写核对.png'),
      fullPage: true,
      animations: 'disabled'
    })
  const value = (await draft.inputValue()) + '我还负责跟踪缺陷修复情况。'
  await draft.fill(value)
  await page.getByRole('button', { name: '确认提交' }).click()
  const report = page.getByRole('link', { name: '查看陪练点评' })
  await expect(report).toBeVisible({ timeout: 29000 })
  await report.click()
  await expect(page.getByText('语音转写 · 已确认')).toBeVisible()
  await expect(page.getByText(value, { exact: true })).toBeVisible()
  await expect(page.getByText('不计技术分')).toBeVisible()
  expect(broadcasts).toBe(1)
  expect(await page.pageErrors()).toEqual([])
})
