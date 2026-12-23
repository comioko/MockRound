import { expect, test, type Page } from '@playwright/test'
import type { Card, Report, Screen } from '../src/interviews'
import type { Catalog } from '../src/types'
import { checkWidth, register } from './student-helpers'

// All generation calls in these tests are intercepted; no model or account is used.
const catalog: Catalog = {
  topics: [{ id: 1, name: 'Java 集合', directions: 'Java 后端', summary: '集合' }],
  questions: [
    {
      id: 1,
      family: 'java-bank',
      revision: 1,
      topicId: 1,
      concept: 'Map 查询语义',
      difficulty: '基础',
      kind: '简答',
      prompt: '如何判断键是否存在？'
    }
  ],
  interviewTracks: [
    {
      direction: 'Java 后端',
      focuses: [{ topicId: 1, topic: 'Java 集合', concept: 'Map 查询语义', difficulty: '基础' }]
    },
    {
      direction: 'Python 开发',
      focuses: [
        { topicId: -101, topic: 'Python', concept: '可变默认参数', difficulty: '基础' },
        { topicId: -101, topic: 'Python', concept: '浅拷贝', difficulty: '基础' }
      ]
    },
    {
      direction: 'Go 开发',
      focuses: [{ topicId: -102, topic: 'Go', concept: '切片共享', difficulty: '基础' }]
    },
    { direction: 'C++ 开发', focuses: [{ topicId: -103, topic: 'C++', concept: 'RAII', difficulty: '基础' }] }
  ]
}
const card = (): Card => ({
  id: 88,
  kind: 'TECH',
  guided: false,
  tailored: false,
  followLimit: 0,
  direction: 'Python 开发',
  difficulty: '基础',
  stage: 'QUESTION',
  count: 1,
  answered: 0,
  followUps: 0,
  hasProject: false,
  createdAt: '2026-12-23T09:00:00',
  finishedAt: null,
  questionMode: 'AI'
})
const screen = (): Screen => ({
  session: card(),
  roundId: 'saved-round',
  position: 1,
  prompt: 'Python 连续两次调用省略列表参数的函数，为什么保留上次的元素？',
  topic: 'Python',
  followNumber: 0,
  recoverable: false,
  transcript: [],
  hint: '',
  feedback: null,
  preset: false,
  awaitingRepeat: false
})
const report = (): Report => ({
  session: { ...card(), stage: 'FINISHED', finishedAt: '2026-12-23T09:02:00', answered: 1 },
  background: { project: '', intro: null, projectPrompt: '', projectAnswer: null, coaching: null },
  entries: [
    {
      question: {
        id: 0,
        family: 'session-python-1',
        revision: 1,
        topicId: -101,
        concept: '可变默认参数',
        difficulty: '基础',
        kind: '场景分析',
        prompt: screen().prompt
      },
      topic: 'Python',
      questionOrigin: 'AI',
      generationNotice: 'AI 生成参考，未经独立审核。',
      answers: [
        {
          roundId: 'saved-round',
          question: screen().prompt,
          text: '默认列表会重复使用。',
          inputMode: 'TEXT',
          target: null,
          trigger: '',
          skipped: false
        }
      ],
      outcome: '待评价',
      result: null,
      initial: null,
      initialRetried: false,
      usedHint: false,
      previous: [],
      correction: '',
      explanation: {
        reference: '函数定义时创建默认对象；省略参数的调用复用该对象。',
        points: ['默认对象在定义时创建'],
        sources: [
          {
            id: 0,
            title: 'Python 官方 · 默认参数',
            url: 'https://docs.python.org/3/tutorial/controlflow.html#default-argument-values',
            revision: 1,
            quote: '默认对象在函数定义时创建。',
            withdrawn: false
          }
        ]
      }
    }
  ],
  topics: []
})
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
      '/api/services': { llm: false, speech: false },
      '/api/profile': { title: '', content: '' },
      '/api/interviews': [],
      '/api/interviews/88': screen(),
      '/api/interviews/88/report': report()
    }[path]
    if (json !== undefined) return route.fulfill({ json })
    unexpected.push(path)
    return route.fulfill({ status: 500, json: { message: '未预期的请求' } })
  })
  return unexpected
}
test.afterEach(async ({ page }) => expect(await page.pageErrors()).toEqual([]))

test('新方向默认动态出题，题库模式如实显示空态，模式和方向切换清除岗位原文', async ({ page }) => {
  const unexpected = await boot(page)
  await page.goto('/')
  await page.getByRole('button', { name: 'Python 开发', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Python 开发面试' })).toBeVisible()
  await expect(page.getByText('2 道主问题')).toBeVisible()
  await expect(page.getByText('当前方向提供 AI 动态面试，专项题库尚未收录该方向的题目。')).toBeVisible()
  await page.getByRole('link', { name: '进入面试准备', exact: true }).click()
  await expect(page.getByRole('button', { name: 'AI 动态出题', exact: true })).toHaveAttribute(
    'aria-pressed',
    'true'
  )
  await expect(page.getByText('可用 2 个考点')).toBeVisible()
  await page.getByRole('button', { name: '按岗位组卷', exact: true }).click()
  const jd = page.getByLabel('岗位描述（JD）', { exact: true })
  await jd.fill('Python 项目使用浅拷贝')
  await page.getByRole('button', { name: '手动选择考点', exact: true }).click()
  await page.getByRole('button', { name: '浅拷贝', exact: true }).click()
  await page.getByLabel('求职方向').selectOption('Go 开发')
  await expect(jd).toHaveValue('')
  await expect(page.getByRole('button', { name: '开始文字面试' })).toBeDisabled()
  await jd.fill('Go 岗位要求')
  await page.getByRole('button', { name: '题库抽题', exact: true }).click()
  await expect(jd).toHaveValue('')
  await expect(page.getByText('可用 0 题')).toBeVisible()
  await expect(page.getByRole('button', { name: '开始文字面试' })).toBeDisabled()
  await page.getByRole('button', { name: 'AI 动态出题', exact: true }).click()
  await page.getByRole('button', { name: '按考点出题', exact: true }).click()
  await expect(page.getByText('可用 1 个考点')).toBeVisible()
  await page.getByRole('button', { name: '辅导模式', exact: true }).click()
  await expect(page.getByText('可用 0 题')).toBeVisible()
  await expect(page.getByRole('button', { name: '开始文字面试' })).toBeDisabled()
  await page.setViewportSize({ width: 320, height: 820 })
  await checkWidth(page)
  expect(unexpected).toEqual([])
})

test('生成时仅发送当前岗位与考点，刷新沿用题目，报告注明来源且没有共享题纠错入口', async ({ page }) => {
  const unexpected = await boot(page)
  const starts: Record<string, unknown>[] = []
  await page.route('**/api/interviews', (route) => {
    if (route.request().method() !== 'POST') return route.fallback()
    starts.push(route.request().postDataJSON())
    return route.fulfill({ json: screen() })
  })
  await page.goto('/interview?direction=Python%20开发&plan=job')
  await page.getByLabel('面试难度').selectOption('基础')
  await page.getByLabel('每题追问上限').selectOption('0')
  await page.getByLabel('岗位描述（JD）', { exact: true }).fill('了解 Python 可变默认参数')
  await page.getByRole('button', { name: '手动选择考点', exact: true }).click()
  await page.getByRole('button', { name: '可变默认参数', exact: true }).click()
  await page.getByRole('button', { name: '开始文字面试' }).click()
  await expect(page.locator('.room-question')).toHaveText(screen().prompt)
  expect(starts).toEqual([
    expect.objectContaining({
      questionMode: 'AI',
      direction: 'Python 开发',
      jobDescription: '了解 Python 可变默认参数',
      count: 1,
      targets: [{ topicId: -101, concept: '可变默认参数' }]
    })
  ])
  await expect(page.getByText(/函数定义时创建默认对象|参考答案/)).toHaveCount(0)
  await page.reload()
  await expect(page.locator('.room-question')).toHaveText(screen().prompt)
  expect(starts).toHaveLength(1)
  await page.goto('/reports/88')
  await expect(page.getByText('AI 动态题', { exact: true })).toBeVisible()
  await expect(page.getByText('AI 生成参考，未经独立审核。', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '题目纠错与评价反馈' })).toHaveCount(0)
  await page.getByText('依据 1 · Python 官方 · 默认参数').click()
  await expect(page.getByRole('link', { name: '查看来源', exact: true })).toHaveAttribute(
    'href',
    'https://docs.python.org/3/tutorial/controlflow.html#default-argument-values'
  )
  await page.getByRole('link', { name: '继续同方向模拟' }).click()
  await expect(page.getByLabel('求职方向')).toHaveValue('Python 开发')
  await expect(page.getByRole('button', { name: 'AI 动态出题', exact: true })).toHaveAttribute(
    'aria-pressed',
    'true'
  )
  expect(unexpected).toEqual([])
})

test('备用题报告保留来源说明，原有题库会话再来一场仍选题库', async ({ page }) => {
  const unexpected = await boot(page)
  const data = report()
  data.entries[0]!.questionOrigin = 'FALLBACK'
  data.entries[0]!.generationNotice = '模型暂不可用，本题使用已核对的备用题。'
  await page.route('**/api/interviews/88/report', (r) => r.fulfill({ json: data }))
  await page.goto('/reports/88')
  await expect(page.getByText('备用题', { exact: true })).toBeVisible()
  await expect(page.getByText(data.entries[0]!.generationNotice)).toBeVisible()
  data.session.questionMode = 'BANK'
  data.session.direction = 'Java 后端'
  await page.reload()
  await page.getByRole('link', { name: '再来一场', exact: true }).click()
  await expect(page.getByRole('button', { name: '题库抽题', exact: true })).toHaveAttribute(
    'aria-pressed',
    'true'
  )
  expect(unexpected).toEqual([])
})

test.describe('真实离线服务的动态备用题', () => {
  test.skip(process.env.MOCKROUND_TEST_OFFLINE !== 'true', '只能在关闭模型的本地服务执行')
  test('Go 主问题保存后可恢复，并在结束报告中标记备用题', async ({ page }) => {
    await register(page)
    await page.getByRole('button', { name: 'Go 开发', exact: true }).click()
    await page.getByRole('link', { name: '进入面试准备', exact: true }).click()
    await page.getByRole('button', { name: '纯文字', exact: true }).click()
    await page.getByLabel('主问题数量').selectOption('1')
    await page.getByLabel('每题追问上限').selectOption('0')
    await page.getByRole('button', { name: '开始文字面试' }).click()
    await page.getByRole('button', { name: '跳过本轮' }).click()
    const prompt = await page.locator('.room-question').innerText()
    await page.reload()
    await expect(page.locator('.room-question')).toHaveText(prompt)
    await page.getByRole('button', { name: '跳过本轮' }).click()
    await expect(page).toHaveURL(/\/reports\/\d+$/)
    await expect(page.getByText('备用题', { exact: true })).toBeVisible()
    await expect(page.locator('.prompt')).toHaveText(prompt)
  })
})
