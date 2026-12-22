import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'

test('管理员从资料选段进入编题，修订草稿不能影响可见题库', async ({ page }) => {
  test.skip(!process.env.MOCKROUND_TEST_ADMIN_PASSWORD, '需提供本地测试管理员密码')
  const r = await page.request.post('/api/auth/login', {
    data: {
      username: 'admin',
      password: process.env.MOCKROUND_TEST_ADMIN_PASSWORD
    }
  })
  expect(r.ok()).toBeTruthy()
  const token = (await r.json()).token
  const headers = { Authorization: 'Bearer ' + token }
  const marker = 'UI 草稿 ' + randomUUID().slice(0, 8)
  await page.addInitScript((t) => sessionStorage.setItem('mockround.session', t), token)
  try {
    await page.goto('/admin')
    await page.getByRole('button', { name: '参考资料', exact: true }).click()
    await page.locator('.admin-record').filter({ hasText: '设备借用天数' }).first().click()
    await page.getByRole('button', { name: /用全文编题/ }).click()
    await expect(page.getByRole('heading', { name: '从已确认的资料生成草稿' })).toBeVisible()
    await page.getByRole('button', { name: '返回题目列表' }).click()
    await page.locator('.admin-record:visible').filter({ hasText: '借用接口' }).first().click()
    await page.getByRole('button', { name: '新建修订版' }).click()
    await page.getByLabel('题干', { exact: true }).fill(marker)
    await page.getByRole('button', { name: '保存草稿' }).click()
    await expect(page.getByRole('heading', { name: marker })).toBeVisible()
    const publicData = await page.request.get('/api/catalog')
    expect(await publicData.text()).not.toContain(marker)
    await page.getByRole('button', { name: '完整', exact: true }).click()
    await expect(page.getByText(/人工预期/).first()).toBeVisible()
    await expect(page.getByRole('button', { name: '审核并发布' })).toBeDisabled()
    await page.getByRole('checkbox', { name: /已核对资料/ }).check()
    await expect(page.getByRole('button', { name: '审核并发布' })).toBeEnabled()
    page.once('dialog', (d) => d.accept())
    await page.getByRole('button', { name: '删除草稿' }).click()
    await expect(page.getByRole('button', { name: '手工编题' })).toBeVisible()
  } finally {
    const res = await page.request.get('/api/admin/questions', { headers })
    const leftover = (await res.json()).find(
      (q: { prompt: string; state: string }) => q.prompt === marker && q.state === 'DRAFT'
    )
    if (leftover) await page.request.delete('/api/admin/questions/' + leftover.id, { headers })
    await page.request.post('/api/auth/logout', { headers })
  }
})
