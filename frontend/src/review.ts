import type { Entry } from './interviews'
import type { Mark, Question } from './types'

export const categories = {
  first: '初答覆盖',
  later: '追问后补齐',
  weak: '仍需练习',
  uncertain: '轮次未确认'
}
export type Category = keyof typeof categories
type Point = { entry: number; mark: Mark; category: Category; priority: number }

// An excerpt from a later turn alone doesn't prove the point was missing from the initial answer.
export function coverage(e: Entry, m: Mark): Category {
  if (m.status !== '已覆盖') return 'weak'
  const original = e.initial?.items.find((i) => i.index === m.index)
  if (original?.status === '已覆盖') return 'first'
  if (original && original.status !== '待核查' && m.turn > 0) return 'later'
  return !original && m.turn === 0 ? 'first' : 'uncertain'
}

export function canCompareScores(row?: Entry) {
  if (!row?.initial?.max || !row.result?.max || !row.answers.slice(1).some((a) => !a.skipped)) return false
  const result = row.result
  return (
    row.initial.items.length === result.items.length &&
    row.initial.items.every((m, i) => {
      const final = result.items[i]
      return m.index === final.index && (m.status === '待核查') === (final.status === '待核查')
    })
  )
}

export function studyPlan(entries: Entry[]) {
  const points: Point[] = []
  for (const [entry, e] of entries.entries()) {
    if (e.outcome !== '已作答' || !e.result) continue
    for (const mark of e.result.items) {
      if (mark.status === '待核查') continue
      const category = coverage(e, mark)
      const priority =
        mark.status === '有误'
          ? 0
          : mark.status === '部分覆盖'
            ? 1
            : mark.status === '未提及'
              ? 2
              : category === 'later'
                ? 3
                : e.usedHint || e.previous?.length
                  ? 4
                  : 5
      points.push({ entry, mark, category, priority })
    }
  }
  const sorted = points.slice().sort((a, b) => a.priority - b.priority)
  const focus = sorted.find((point) => point.priority < 5)
  const buckets = (Object.keys(categories) as Category[])
    .map((key) => ({
      key,
      name: categories[key],
      items: sorted.filter((p) => p.category === key)
    }))
    .filter((bucket) => bucket.key !== 'uncertain' || bucket.items.length)
  return { points, buckets, focus }
}

export function nextPractice(entry: Entry, all: Question[]) {
  const q = entry.question
  const same = all.filter((x) => x.topicId === q.topicId && x.concept === q.concept)
  return same.find((x) => x.family !== q.family) || same[0]
}
