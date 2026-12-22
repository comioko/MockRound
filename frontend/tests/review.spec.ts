import { test, expect } from '@playwright/test'
import { coverage, studyPlan, canCompareScores } from '../src/review'
import type { Entry } from '../src/interviews'
import type { Mark, Grade } from '../src/types'

const mark = (status: string, turn = 0): Mark => ({ index: 0, status, turn }) as Mark
const grade = (m: Mark): Grade => ({
  items: [m],
  max: 1,
  score: m.status === '已覆盖' ? 1 : 0,
  assessed: 1,
  advice: ''
})
const example = (m: Mark, initial?: Mark): Entry =>
  ({ outcome: '已作答', result: grade(m), initial: initial ? grade(initial) : null }) as Entry

test('只有能对照初答的要点才算追问后补齐', () => {
  const final = mark('已覆盖', 1)
  expect(coverage(example(final), final)).toBe('uncertain')
  expect(coverage(example(final, mark('待核查')), final)).toBe('uncertain')
  expect(coverage(example(final, mark('已覆盖')), final)).toBe('first')
  expect(coverage(example(final, mark('未提及')), final)).toBe('later')
})

test('优先复习错误，排除待评和待核查', () => {
  const deferred = example(mark('有误'))
  deferred.outcome = '待评价'
  const plan = studyPlan([
    example(mark('已覆盖', 1), mark('未提及')),
    example(mark('未提及')),
    deferred,
    example(mark('待核查')),
    example(mark('有误'))
  ])
  expect(plan.points).toHaveLength(3)
  expect(plan.focus?.entry).toBe(4)
  expect(plan.buckets.find((x) => x.key === 'weak')?.items).toHaveLength(2)
  expect(plan.buckets.find((x) => x.key === 'later')?.items).toHaveLength(1)
})

test('仅实际补答且两次评分范围一致时对比初答分和最终分', () => {
  const entry = example(mark('已覆盖', 1), mark('未提及'))
  const text = { skipped: false } as Entry['answers'][number]
  entry.answers = [text]
  expect(canCompareScores(entry)).toBe(false)
  entry.answers.push({ ...text, skipped: true })
  expect(canCompareScores(entry)).toBe(false)
  entry.answers[1] = text
  expect(canCompareScores(entry)).toBe(true)
  entry.initial = grade(mark('待核查'))
  expect(canCompareScores(entry)).toBe(false)
})
