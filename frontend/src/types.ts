export type User = {
  id: number
  username: string
  displayName: string
  role: 'STUDENT' | 'ADMIN'
  enabled: boolean
}
export type Session = { token: string; user: User }
export type Topic = { id: number; name: string; directions: string; summary: string }
export type Question = {
  id: number
  family: string
  revision: number
  topicId: number
  concept: string
  difficulty: string
  kind: string
  prompt: string
}
export type InterviewFocus = { topicId: number; topic: string; concept: string; difficulty: string }
export type InterviewTrack = { direction: string; focuses: InterviewFocus[] }
export type Catalog = { topics: Topic[]; questions: Question[]; interviewTracks?: InterviewTrack[] }
export type Progress = {
  family: string
  favorite: boolean
  review: boolean
  mastery: string
  attempts: number
  lastAt: string | null
  originInterview: number | null
}
export type Feedback = { id: number; questionId: number; message: string; reply: string; createdAt: string }
export type Source = {
  id: number
  title: string
  url: string
  revision: number
  quote: string
  withdrawn: boolean
}
export type Explanation = { reference: string; points: string[]; sources: Source[] }
export type Mark = {
  index: number
  point: string
  status: string
  score: number
  max: number
  evidence: string
  turn: number
  reason: string
  source: Source
  extra: Source | null
}
export type Grade = { items: Mark[]; score: number; max: number; assessed: number; advice: string }
export type Attempt = {
  id: number
  question: Question
  answer: string
  mode: 'SELF' | 'AI'
  usedHint: boolean
  selfRating: string
  createdAt: string
  originInterview: number | null
  result: Grade | null
  correction: string
  explanation: Explanation
}
