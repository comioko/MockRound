import { expect, type Page } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import type { Catalog } from '../src/types'

export async function readCatalog(page: Page): Promise<Catalog> {
  const response = await page.request.get('/api/catalog')
  expect(response.ok()).toBe(true)
  return response.json()
}

export function directionQuestionCount(catalog: Catalog, direction: string) {
  const topics = new Set(
    catalog.topics.filter((t) => t.directions.split(',').includes(direction)).map((t) => t.id)
  )
  return catalog.questions.filter((q) => topics.has(q.topicId)).length
}

export async function register(page: Page) {
  const name = 'e2e_' + randomUUID().slice(0, 8)
  console.log('Test student', name)
  await page.goto('/login')
  await page.getByText('还没有账号？注册学生账号').click()
  await page.getByLabel('账号', { exact: true }).fill(name)
  await page.getByLabel('昵称').fill('测试同学')
  await page.locator('input[type=password]').fill(randomUUID())
  await page.getByRole('button', { name: '注册并登录' }).click()
  await expect(page.getByRole('heading', { name: 'Java 后端面试' })).toBeVisible()
}
export async function checkWidth(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBe(0)
}

export async function submit(page: Page, answer: string) {
  await page.locator('#answer').fill(answer)
  await page.getByRole('button', { name: '确认提交' }).click()
}

export async function boundaryQuestion(page: Page, follow: number, guided: boolean) {
  await page.getByRole('button', { name: '软件测试', exact: true }).click()
  await page.getByRole('link', { name: guided ? '技术题辅导' : '进入面试准备' }).click()
  if (!guided) await page.getByRole('button', { name: '题库抽题', exact: true }).click()
  await page.getByRole('button', { name: '纯文字' }).click()
  await expect(page.getByLabel('求职方向')).toHaveValue('软件测试')
  await expect(page.getByLabel('主问题数量')).toHaveValue('2')
  await page.getByLabel('面试难度').selectOption('基础')
  await page.getByLabel('每题追问上限').selectOption(String(follow))
  await page.getByRole('button', { name: '按岗位组卷', exact: true }).click()
  await page.getByRole('button', { name: '手动选择考点', exact: true }).click()
  await page.getByRole('button', { name: '输入边界', exact: true }).click()
  await expect(page.getByText('已选 1 / 10 个考点，每个考点抽 1 题')).toBeVisible()
  await page.getByRole('button', { name: '开始文字面试' }).click()
  if (!guided) await page.getByRole('button', { name: '跳过本轮' }).click()
  await expect(page.locator('.room-question')).toContainText('借用接口')
}
