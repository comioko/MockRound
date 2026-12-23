import type { Question, Explanation, Grade } from './types'

export type QuestionMode = 'AI' | 'BANK'
export type Focus = { topicId: number; concept: string }
export type Match = Focus & { evidence: string }
export type Matches = { matches: Match[]; gaps: string[]; usedModel: boolean }
export const kinds = {
  TECH: '技术面试',
  PROJECT: '项目深挖',
  INTRO: '自我介绍',
  BEHAVIOR: '综合素质'
} as const
export type Kind = keyof typeof kinds
export const outlines = {
  PROJECT: ['项目目标', '个人职责', '方案取舍', '验证方法'],
  INTRO: ['求职方向', '一段经历', '具体成果', '岗位匹配'],
  BEHAVIOR: ['背景与分歧', '我的任务', '具体行动', '结果与反思']
} as const
export const suggestedCount = (direction: string) => {
  if (direction === '软件测试' || direction === '前端开发') return 2
  return direction === '数据库开发' ? 3 : 5
}
export function interviewName(r: Card) {
  return r.kind && r.kind !== 'TECH' ? kinds[r.kind] + '陪练' : r.direction + (r.guided ? '技术辅导' : '面试')
}
export function preparationLink(r: Card) {
  return {
    path: '/interview',
    query: {
      direction: r.direction,
      kind: r.kind,
      mode: r.guided ? 'guide' : 'mock',
      questionMode: r.questionMode || 'BANK',
      ...(r.tailored ? { plan: 'job' } : {})
    }
  }
}
export type Card = {
  questionMode?: QuestionMode
  id: number
  kind: Kind
  guided: boolean
  tailored: boolean
  followLimit: number
  direction: string
  difficulty: string
  stage: string
  count: number
  answered: number
  followUps: number
  hasProject: boolean
  createdAt: string
  finishedAt: string | null
}
export type Answer = {
  roundId: string
  question: string
  text: string
  inputMode: string
  target: number | null
  trigger: string
  skipped: boolean
}
export type Background = {
  coaching: { answers: Answer[]; feedback: CoachFeedback | null } | null
  project: string
  intro: Answer | null
  projectPrompt: string
  projectAnswer: Answer | null
  projectDialogue?: {
    answers: Answer[]
    prompt: string
    trigger: string
    outcome: string
  } | null
}
export type CoachFeedback = {
  quote: string
  strength: string
  gap: string
  advice: string
  selfCheck: boolean
}
export type Screen = {
  preset: boolean
  awaitingRepeat: boolean
  hint: string
  feedback: Entry | null
  session: Card
  roundId: string
  position: number
  prompt: string
  topic: string
  followNumber: number
  recoverable: boolean
  transcript: Answer[]
}
export type Entry = {
  questionOrigin?: 'BANK' | 'AI' | 'FALLBACK'
  generationNotice?: string
  initial: Grade | null
  initialRetried: boolean
  usedHint: boolean
  previous: { answers: Answer[]; result: Grade | null; usedHint: boolean }[]
  question: Question
  topic: string
  answers: Answer[]
  outcome: string
  result: Grade | null
  explanation: Explanation | null
  correction: string
}
export type TopicScore = { name: string; score: number; max: number; assessed: number; applicable: number }
export type Report = { session: Card; background: Background; entries: Entry[]; topics: TopicScore[] }
export type Profile = { title: string; content: string }
export type Services = { speech: boolean; llm: boolean }
export const autoVoiceKey = 'mockround.voice'
