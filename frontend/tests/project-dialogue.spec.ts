import { test, expect, type Page } from '@playwright/test'
import type { Answer, Card, Report, Screen } from '../src/interviews'
import type { Catalog, Question } from '../src/types'
import { checkWidth } from './student-helpers'

// All API calls are intercepted. These checks need Vite, but no database, account, or model.
const projectOpening = '请介绍一个你负责的项目，以及你做过的技术决策。'
const firstQuestion = '这次性能优化中，你个人具体负责了哪一部分？'
const nextQuestion = '如果卖家下架商品时缓存删除失败，你会如何处理？'
const firstAnswer = '我们开发了校园二手交易平台，使用 Redis 优化了查询性能。'
const secondAnswer = '我主要负责商品详情的缓存设计。'
const thirdAnswer = '我会记录失败任务并重试，同时设置缓存过期时间。'
const question: Question = {
  id: 11,
  family: 'test-question',
  revision: 1,
  topicId: 1,
  concept: 'Map 查询语义',
  difficulty: '基础',
  kind: '简答',
  prompt: 'HashMap 的 get 返回 null 时，怎样区分键不存在和映射值为空？'
}
const catalog: Catalog = {
  topics: [{ id: 1, name: 'Java 集合', directions: 'Java 后端', summary: '集合查询' }],
  questions: [question]
}
const card = (): Card => ({
  id: 77,
  kind: 'TECH',
  guided: false,
  tailored: false,
  followLimit: 2,
  direction: 'Java 后端',
  difficulty: '基础',
  stage: 'PROJECT',
  count: 1,
  answered: 0,
  followUps: 0,
  hasProject: true,
  createdAt: '2026-12-23T09:00:00',
  finishedAt: null
})
const answer = (number: number, question: string, text: string, trigger = ''): Answer => ({
  roundId: 'project-' + number,
  question,
  text,
  inputMode: 'TEXT',
  target: null,
  trigger,
  skipped: false
})
const chain = () => [
  answer(0, projectOpening, firstAnswer),
  answer(1, firstQuestion, secondAnswer, '使用 Redis 优化了查询性能'),
  answer(2, nextQuestion, thirdAnswer, '商品详情的缓存设计')
]
const screen = (): Screen => ({
  session: card(),
  roundId: 'project-0',
  position: 1,
  prompt: projectOpening,
  topic: '项目经历',
  followNumber: 0,
  recoverable: false,
  transcript: [],
  preset: false,
  awaitingRepeat: false,
  hint: '',
  feedback: null
})
const report = (): Report => {
  const answers = chain()
  return {
    session: { ...card(), stage: 'FINISHED', followUps: 2, finishedAt: '2026-12-23T09:08:00' },
    background: {
      project: '校园二手交易平台',
      intro: answer(-1, '请做个自我介绍。', '我是一名计算机专业学生。'),
      projectPrompt: projectOpening,
      projectAnswer: answers[0],
      projectDialogue: { answers, prompt: '', trigger: '', outcome: 'LIMIT' },
      coaching: null
    },
    entries: [
      {
        question,
        topic: 'Java 集合',
        answers: [],
        outcome: '未考查',
        result: null,
        initial: null,
        explanation: null,
        correction: '',
        initialRetried: false,
        usedHint: false,
        previous: []
      }
    ],
    topics: []
  }
}
async function boot(page: Page) {
  const unexpected: string[] = []
  await page.addInitScript(() => {
    sessionStorage.setItem('mockround.session', 'fixture-session')
    sessionStorage.setItem('mockround.voice', 'off')
  })
  await page.route('**/api/**', (route) => {
    const path = new URL(route.request().url()).pathname
    const json = {
      '/api/auth/me': { id: 1, username: 'fixture', displayName: '测试同学', role: 'STUDENT', enabled: true },
      '/api/catalog': catalog,
      '/api/progress': [],
      '/api/services': { llm: true, speech: false },
      '/api/profile': { title: '', content: '' },
      '/api/interviews': []
    }[path]
    if (json !== undefined) return route.fulfill({ json })
    unexpected.push(path)
    return route.fulfill({ status: 500, json: { message: '未预期的测试请求' } })
  })
  return unexpected
}
test.afterEach(async ({ page }) => expect(await page.pageErrors()).toEqual([]))

test('项目连续两次追问，刷新恢复同一问题，报告保留原话且不重复初答', async ({ page }) => {
  const unexpected = await boot(page)
  let current = screen()
  const submitted: { action: string; text: string; roundId: string }[] = []
  await page.route('**/api/interviews/77', (route) => route.fulfill({ json: current }))
  await page.route('**/api/interviews/77/report', (route) => route.fulfill({ json: report() }))
  await page.route('**/api/interviews/77/answer', (route) => {
    const input = route.request().postDataJSON()
    submitted.push(input)
    const index = submitted.filter((a) => a.action === 'ANSWER').length
    const next = index === 1 ? firstQuestion : nextQuestion
    if (input.action === 'END') current = { ...current, session: { ...current.session, stage: 'FINISHED' } }
    else if (index === 3) {
      current = {
        ...current,
        session: { ...current.session, stage: 'QUESTION', followUps: 2 },
        roundId: 'technical-0',
        topic: 'Java 集合',
        prompt: question.prompt,
        followNumber: 0,
        transcript: chain()
      }
    } else {
      current = {
        ...current,
        session: { ...current.session, followUps: index - 1 },
        roundId: 'project-' + index,
        prompt: next,
        followNumber: index,
        transcript: chain().slice(0, index)
      }
    }
    return route.fulfill({ json: current })
  })
  await page.goto('/interview/77')
  await expect(page.locator('.call-progress')).toHaveText('项目经历')
  for (const [index, text] of [firstAnswer, secondAnswer, thirdAnswer].entries()) {
    await page.getByLabel('文字回答', { exact: true }).fill(text)
    await page.getByRole('button', { name: '确认提交', exact: true }).click()
    if (index < 2) {
      await expect(page.locator('.call-progress')).toHaveText('项目经历 · 追问 ' + (index + 1))
      await expect(page.locator('.room-question')).toHaveText(index === 0 ? firstQuestion : nextQuestion)
      await page.reload()
      await expect(page.locator('.call-progress')).toHaveText('项目经历 · 追问 ' + (index + 1))
      await expect(page.getByLabel('文字回答', { exact: true })).toBeEmpty()
    }
  }
  await expect(page.locator('.call-progress')).toHaveText('主问题 1 / 1')
  await expect(page.locator('.room-question')).toHaveText(question.prompt)
  await expect(page.getByText(/参考答案|实时评分|给我提示/)).toHaveCount(0)
  await page.getByRole('button', { name: '结束面试', exact: true }).click()
  await page.getByRole('button', { name: '确认结束', exact: true }).click()
  await expect(page).toHaveURL(/\/reports\/77$/)
  const project = page.locator('details').filter({ has: page.locator('summary', { hasText: '项目经历' }) })
  await expect(project).toContainText('项目追问 2')
  for (const text of [firstAnswer, secondAnswer, thirdAnswer]) {
    await expect(project.locator('pre').filter({ hasText: text })).toHaveCount(1)
  }
  await expect(project).toContainText('针对上一轮回答「商品详情的缓存设计」')
  await expect(project).toContainText('不计技术分')
  await expect(page.getByText('暂无可评数据', { exact: true })).toBeVisible()
  await expect(page.getByText('已答 0 / 1 道技术主问题 · 2 次追问')).toBeVisible()
  await checkWidth(page)
  await page.setViewportSize({ width: 390, height: 844 })
  await checkWidth(page)
  expect(submitted.map((a) => a.roundId)).toEqual(['project-0', 'project-1', 'project-2', 'technical-0'])
  expect(unexpected).toEqual([])
})

test('老记录仅有一条项目回答时仍能回看，自我介绍单列', async ({ page }) => {
  const unexpected = await boot(page)
  const old = report()
  delete old.background.projectDialogue
  old.session.followUps = 0
  await page.route('**/api/interviews/77/report', (route) => route.fulfill({ json: old }))
  await page.goto('/reports/77')
  await expect(page.getByText(firstAnswer, { exact: true })).toHaveCount(1)
  await expect(page.getByText('项目追问 1', { exact: true })).toHaveCount(0)
  await page.locator('summary', { hasText: '自我介绍' }).click()
  await expect(page.getByText('我是一名计算机专业学生。', { exact: true })).toBeVisible()
  expect(unexpected).toEqual([])
})

test('恢复项目追问超时后继续技术题，报告解释原因并保留已确认回答', async ({ page }) => {
  const unexpected = await boot(page)
  let current = {
    ...screen(),
    session: { ...card(), stage: 'GRADING' },
    roundId: 'project-processing',
    recoverable: true,
    transcript: chain().slice(0, 1)
  }
  const recovered = report()
  recovered.background.projectDialogue!.answers = chain().slice(0, 1)
  recovered.background.projectDialogue!.outcome = 'RECOVERED'
  recovered.session.followUps = 0
  await page.route('**/api/interviews/77', (route) => route.fulfill({ json: current }))
  await page.route('**/api/interviews/77/answer', (route) => {
    const input = route.request().postDataJSON()
    expect(input.action).toBe('RECOVER')
    current = {
      ...current,
      session: { ...current.session, stage: 'QUESTION' },
      roundId: 'technical-0',
      prompt: question.prompt,
      topic: 'Java 集合',
      recoverable: false
    }
    return route.fulfill({ json: current })
  })
  await page.route('**/api/interviews/77/report', (route) => route.fulfill({ json: recovered }))
  await page.goto('/interview/77')
  await expect(page.getByRole('button', { name: '确认提交', exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: '使用备用流程继续' }).click()
  await expect(page.locator('.room-question')).toHaveText(question.prompt)
  await page.goto('/reports/77')
  await expect(page.getByText('项目追问等待超时，恢复后已保留回答并继续技术题。')).toBeVisible()
  await expect(page.getByText(firstAnswer, { exact: true })).toHaveCount(1)
  await expect(page.getByText('项目追问 1', { exact: true })).toHaveCount(0)
  expect(unexpected).toEqual([])
})

test('准备页明确项目追问上限，关闭追问后相应更新说明', async ({ page }) => {
  const unexpected = await boot(page)
  await page.goto('/interview')
  await page.getByRole('checkbox', { name: '加入项目经历提问' }).check()
  await page.getByLabel('项目背景', { exact: true }).fill('校园二手交易平台')
  await page.getByLabel('每题追问上限').selectOption('2')
  await expect(
    page.getByText('面试官会根据你的项目回答继续追问，最多 2 次；回答充分时直接进入技术题。')
  ).toBeVisible()
  await page.getByLabel('每题追问上限').selectOption('0')
  await expect(page.getByText('项目回答后直接进入技术题，本场不追加追问。')).toBeVisible()
  expect(unexpected).toEqual([])
})
