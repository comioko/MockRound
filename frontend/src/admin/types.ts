import type { Grade, Question } from '../types'

export type Material = {
  id: number
  family: string
  revision: number
  topicId: number
  title: string
  url: string
  notes: string
  content: string
  state: string
  createdAt: string
}
export type Item = {
  point: string
  max: number
  grading: string
  mistake: string
  followUp: string
  clarify: string
  materialId: number
  quote: string
}
export type Trial = { type: string; answer: string; scores: number[]; reason: string; next: string }
export type Body = { reference: string; hint: string; origin: string; items: Item[]; trials: Trial[] }
export type Draft = Pick<Question, 'prompt' | 'topicId' | 'kind' | 'difficulty' | 'concept'> & { body: Body }
export type BankQuestion = Question & {
  body: Body
  state: string
  reviewNote: string
  invalidItems: number[]
  createdAt: string
}
export type Preview = { drafts: Draft[]; reason: string }
export type TrialResult = {
  result: Grade
  next: { index: number; question: string; trigger: string } | null
  elapsedMs: number
}
export type Task = { id: number; task: string; outcome: string; elapsedMs: number; createdAt: string }
export const kinds = ['原理解释', '场景分析', '代码阅读', 'SQL 阅读']
export const levels = ['基础', '进阶', '挑战']
export const labels: Record<string, string> = {
  ACTIVE: '可用',
  WITHDRAWN: '已撤回',
  ARCHIVED: '历史版本',
  DRAFT: '待审核',
  PUBLISHED: '已发布',
  DISABLED: '已停用'
}
export function item(materialId = 0): Item {
  return {
    point: '',
    max: 1,
    grading: '结论和关键条件完整得 1 分，部分正确得 0.5 分，错误或未提及得 0 分，接受等价表述。',
    mistake: '',
    followUp: '',
    clarify: '',
    materialId,
    quote: ''
  }
}
export function blank(topicId: number, materialId: number): Draft {
  return {
    topicId,
    concept: '',
    kind: kinds[0],
    difficulty: levels[0],
    prompt: '',
    body: { reference: '', hint: '', origin: '自编', items: [item(materialId), item(materialId)], trials: [] }
  }
}
export function copy<T>(value: T): T {
  return JSON.parse(JSON.stringify(value))
}
export function trialSet(items: Item[]) {
  return ['完整', '部分正确', '典型错误'].map((type, i) => ({
    type,
    answer: '',
    scores: items.map((it) => (i === 0 ? it.max : 0)),
    reason: '',
    next: i === 0 ? '转题' : ''
  }))
}
