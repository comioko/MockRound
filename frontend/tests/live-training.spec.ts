import { test, expect, type Page } from '@playwright/test'
import { join } from 'node:path'
import { register, checkWidth, submit, boundaryQuestion } from './student-helpers'

test.skip(process.env.MOCKROUND_TEST_LIVE !== 'true', '只在显式启用时调用真实模型')
test.setTimeout(210_000)
const live = expect.configure({ timeout: 28000 })
const button = (p: Page, name: string) => p.getByRole('button', { name, exact: true })
const link = (p: Page, name: string | RegExp) => p.getByRole('link', { name })

async function openGradedReport(page: Page) {
  await live(page).toHaveURL(/\/reports\/\d+$/)
  await expect(page.locator('.history-item')).toBeVisible()
  if (await button(page, '重新评价').isVisible()) {
    await button(page, '重新评价').click()
    await expect(page.locator('.score')).toBeVisible({ timeout: 74000 })
  }
  if (await button(page, '补评初答').isVisible()) {
    await button(page, '补评初答').click()
    await expect(page.getByText(/初答分来自面试结束后的单独补评/)).toBeVisible({ timeout: 74000 })
  }
}

async function capture(page: Page, name: string, fullPage = true) {
  if (!process.env.MOCKROUND_CAPTURE_DIR) return
  await page.screenshot({
    path: join(process.env.MOCKROUND_CAPTURE_DIR, name + '.png'),
    fullPage,
    animations: 'disabled'
  })
}

test.beforeEach(async ({ page }) => register(page))
test.afterEach(async ({ page }) => expect(await page.pageErrors()).toEqual([]))

test('根据虚构岗位识别已发布考点和缺口，组卷后顺序与确认内容相符', async ({ page }) => {
  await expect(page.locator('.topic-card')).toHaveCount(3)
  await capture(page, '01-极光首页')
  await button(page, '切换到晴空蓝主题').click()
  await expect(page.locator('.sky .orb img')).toBeVisible()
  await capture(page, '02-晴空蓝首页')
  await link(page, '按岗位组卷').click()
  await button(page, '题库抽题').click()
  await button(page, '纯文字').click()
  await button(page, '填入 Java 实习示例').click()
  await button(page, 'AI 匹配考点').click()
  await live(page.getByText('匹配到 3 个考点')).toBeVisible()
  await expect(page.getByText('AI 与关键词匹配')).toBeVisible()
  await expect(page.getByText('Kafka', { exact: true })).toBeVisible()
  await expect(page.locator('.match-line')).toContainText(['声明式事务', '联合索引', '键的过期时间'])
  await capture(page, '03-岗位匹配')
  await button(page, '开始文字面试').click()
  for (let n = 0; n < 4; n++) {
    await expect(page.locator('.call-progress')).toHaveText(n ? '主问题 ' + n + ' / 3' : '自我介绍')
    await button(page, '跳过本轮').click()
  }
  await expect(page).toHaveURL(/\/reports\/\d+$/)
  await expect(page.locator('.history-item')).toContainText(['声明式事务', '联合索引', '键的过期时间'])
})

test('初答 2 分，追加两个越界条件后得到 4 分，优先推荐同考点的变式题', async ({ page }) => {
  await boundaryQuestion(page, 1, false)
  await submit(page, '输入 1 天应当通过。输入 30 天应当通过。')
  await live(page.locator('.call-progress')).toHaveText('主问题 1 / 1 · 追问 1')
  await live(page.locator('#answer')).toBeVisible()
  await capture(page, '04-技术追问')
  await submit(page, '输入 0 天应当被拒绝。输入 31 天应当被拒绝。')
  await openGradedReport(page)
  await expect(page.getByText('初答 2 / 4', { exact: true })).toBeVisible()
  await expect(page.getByText('补答后 4 / 4', { exact: true })).toBeVisible()
  await expect(page.locator('.coverage-group.first')).toContainText('2')
  await expect(page.locator('.coverage-group.later')).toContainText('2')
  await expect(page.locator('.coverage-group.weak')).toContainText('0')
  await expect(page.getByText('引自追问 1')).toHaveCount(2)
  await page.locator('.coverage-group.later').click()
  await expect(page.locator('.point-line')).toHaveCount(2)
  await capture(page, '05-初答与补答复盘')
  await page.setViewportSize({ width: 375, height: 812 })
  await checkWidth(page)
  await button(page, '换一道练习').click()
  await expect(page.locator('.prompt')).toContainText('5 ≤ size < 50')
  await checkWidth(page)
  await capture(page, '06-手机同考点再练')
})

test('项目深挖根据原话追问，点评引用可在问答中找到', async ({ page }) => {
  await button(page, '切换到晴空蓝主题').click()
  await link(page, /项目深挖/).click()
  await button(page, '纯文字').click()
  await page
    .getByLabel('项目背景')
    .fill('校园二手交易平台，使用 Spring Boot、MySQL 与 Redis 实现商品浏览和上架。')
  await button(page, '开始文字陪练').click()
  await expect(page.getByText('回答提纲')).toBeVisible()
  const first = '我给校园二手平台的热门商品列表加了 Redis 缓存，负责缓存失效逻辑。'
  const last =
    '我比较了只设置过期时间和主动删除缓存两种方案。为了让新上架的商品尽快可见，我在数据库事务提交后删除列表缓存，并用过期时间兜底。'
  await submit(page, first)
  await live(page.getByText('项目深挖 · 追问 1')).toBeVisible()
  await live(page.locator('#answer')).toBeVisible()
  await expect(page.getByText('本轮采用预设追问')).toHaveCount(0)
  await capture(page, '07-项目深挖')
  await submit(page, last)
  await live(link(page, '查看陪练点评')).toBeVisible()
  await link(page, '查看陪练点评').click()
  await expect(page.getByText('不计技术分')).toBeVisible()
  if (await button(page, '重试 AI 点评').isVisible()) await button(page, '重试 AI 点评').click()
  await live(page.getByText('你讲清了什么')).toBeVisible()
  await expect(page.getByText('还需补充')).toBeVisible()
  await expect(page.getByText('不计技术分')).toBeVisible()
  const feedback = (await page.locator('.evidence').innerText()).trim()
  expect(feedback.length).toBeGreaterThan(0)
  expect(first.includes(feedback) || last.includes(feedback)).toBe(true)
  const trigger = await page.getByText(/针对回答「/).innerText()
  expect(first).toContain(trigger.replace('针对回答「', '').replace(/」$/, '').trim())
  await capture(page, '08-项目点评')
  await page.setViewportSize({ width: 360, height: 800 })
  await checkWidth(page)
})

test('首轮独立说出全部边界时，满分且不显示追问补齐', async ({ page }) => {
  await boundaryQuestion(page, 1, false)
  await submit(page, '输入 1 天应当通过。输入 30 天应当通过。输入 0 天应当被拒绝。输入 31 天应当被拒绝。')
  await openGradedReport(page)
  await expect(page.locator('.score')).toHaveText('4 / 4')
  await expect(page.locator('.coverage-group.first')).toContainText('4')
  await expect(page.locator('.coverage-group.later')).toContainText('0')
  await expect(page.getByText(/已评要点都在初答时覆盖/)).toBeVisible()
  await expect(page.getByText(/补答后/)).toHaveCount(0)
  await capture(page, '09-初答完整复盘')
})
