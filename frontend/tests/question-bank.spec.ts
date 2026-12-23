import { expect, test } from '@playwright/test'
import { checkWidth, directionQuestionCount, readCatalog, register } from './student-helpers'

const examples = [
  {
    direction: '前端开发',
    topic: 'JavaScript',
    concept: '任务与微任务顺序',
    source: 'https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Execution_model',
    answer: '先执行当前同步代码，再处理微任务，定时器回调在之后的任务中执行。'
  },
  {
    direction: '前端开发',
    topic: 'Vue',
    concept: '响应式状态与 DOM 更新',
    source: 'https://vuejs.org/guide/essentials/reactivity-fundamentals.html',
    answer: '响应式状态已经改变，DOM 更新会被批量处理；读取更新后的 DOM 应等待 nextTick。'
  },
  {
    direction: '软件测试',
    topic: '软件测试',
    concept: '等价类代表值',
    source: 'https://istqb.org/wp-content/uploads/2024/11/ISTQB_CTFL_Syllabus_v4.0.1.pdf',
    answer: '先分出有效和无效等价类，再为每一类选择代表值，不能只选多个有效值。'
  },
  {
    direction: '数据库开发',
    topic: '数据库事务',
    concept: '事务提交与回滚',
    source: 'https://dev.mysql.com/doc/refman/8.4/en/commit.html',
    answer: '显式事务中尚未提交的更新可以回滚；自动提交已经完成的事务不能靠后续回滚撤销。'
  }
]

for (const example of examples) {
  test(`${example.direction} / ${example.topic} 可筛选新增场景并自测查看来源`, async ({ page }) => {
    await register(page)
    const catalog = await readCatalog(page)
    const topic = catalog.topics.find((t) => t.name === example.topic)
    expect(topic).toBeDefined()
    expect(topic!.directions.split(',')).toContain(example.direction)
    const topicQuestions = catalog.questions.filter((q) => q.topicId === topic!.id)
    const scenarios = topicQuestions.filter((q) => q.concept === example.concept)
    expect(scenarios).toHaveLength(2)
    expect(new Set(scenarios.map((q) => q.prompt)).size).toBe(2)
    expect(scenarios.every((q) => q.difficulty === '基础')).toBe(true)

    await page.goto('/practice')
    await page.getByLabel('求职方向').selectOption(example.direction)
    await expect(
      page.getByText(`共 ${directionQuestionCount(catalog, example.direction)} 道题`)
    ).toBeVisible()
    await page.locator('.chips').getByRole('button', { name: example.topic, exact: true }).click()
    await expect(page.locator('.question-row')).toHaveCount(topicQuestions.length)
    await page.getByLabel('难度', { exact: true }).selectOption('基础')
    await page.getByLabel('搜索题目').fill(example.concept)
    await expect(page.getByText('共 2 道题')).toBeVisible()
    await expect(page.locator('.question-row')).toHaveCount(2)
    for (const scenario of scenarios) {
      await expect(page.getByRole('heading', { name: scenario.prompt, exact: true })).toBeVisible()
    }
    await page.setViewportSize({ width: 390, height: 850 })
    await checkWidth(page)

    await page.locator(`.question-row[href="/practice/${scenarios[0]!.id}"]`).click()
    await expect(page.locator('.prompt')).toHaveText(scenarios[0]!.prompt)
    await page.getByLabel('我的回答', { exact: true }).fill(example.answer)
    const saved = page.waitForResponse(
      (response) =>
        response.url().endsWith(`/api/practice/${scenarios[0]!.id}`) && response.request().method() === 'POST'
    )
    await page.getByRole('button', { name: '自测对照', exact: true }).click()
    const response = await saved
    expect(response.ok()).toBe(true)
    expect(response.request().postDataJSON().mode).toBe('SELF')
    await expect(page.getByRole('heading', { name: '参考解析', exact: true })).toBeVisible()
    const source = page.locator('details').filter({ hasText: '依据 1' })
    await source.locator('summary').click()
    await expect(source.getByRole('link', { name: '查看来源' })).toHaveAttribute('href', example.source)
    await expect(source.locator('.notice')).not.toBeEmpty()
    await checkWidth(page)
    expect(await page.pageErrors()).toEqual([])
  })
}
