import type { Question, Explanation, Grade } from './types'

export type Card = {
  id: number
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
  project: string
  intro: Answer | null
  projectPrompt: string
  projectAnswer: Answer | null
}
export type Screen = {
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
