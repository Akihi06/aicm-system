import { expect, it } from 'vitest'
import { agendaGroups, matchesView, matchesFilters } from './taskFilters'
import type { MyTask } from '../api/privateTasks'

const now = Date.parse('2026-12-14T06:00Z')
const task: MyTask = {
  id: '1',
  title: '测试',
  status: 'IN_PROGRESS',
  source: 'SHARED',
  createdAt: '',
  deadlineState: 'ACTIVE',
  spaceName: '课程小组',
  dueAt: '2026-12-14T16:00Z',
}
it('北京时间次日零点计入未来七天，今天已过期的单独显示', () => {
  expect(matchesView(task, 'upcoming', now)).toBe(true)
  expect(matchesView(task, 'today', now)).toBe(false)
  const past = { ...task, dueAt: '2026-12-14T05:00Z' }
  expect(matchesView(past, 'today', now)).toBe(false)
  expect(matchesView(past, 'overdue', now)).toBe(true)
  expect(matchesView({ ...past, status: 'COMPLETED' }, 'overdue', now)).toBe(false)
  expect(matchesView({ ...task, dueAt: '2026-12-14T15:59Z' }, 'today', now)).toBe(true)
})
it('无截止时间仍属于待完成，日期筛选包含首尾两天', () => {
  const noDate = { ...task, dueAt: undefined }
  const filter = { keyword: '课程', status: '', dueFrom: '2026-12-15', dueTo: '2026-12-15' }
  expect(matchesView(noDate, 'pending', now)).toBe(true)
  expect(matchesFilters(noDate, filter, '')).toBe(false)
  expect(matchesFilters(task, filter, 'SHARED')).toBe(true)
  expect(matchesFilters(task, filter, 'PRIVATE')).toBe(false)
})
it('按北京时间分组，未定日期和已完成分别归档且不重复', () => {
  const past = { ...task, dueAt: '2026-12-14T05:00Z' }
  const groups = agendaGroups(
    [
      { ...past, status: 'COMPLETED' },
      past,
      task,
      { ...task, dueAt: undefined },
      { ...task, dueAt: '2026-12-14T15:59Z' },
    ],
    now,
  )
  expect(groups.map((g) => g.label)).toEqual(['已逾期', '今天', '明天', '无截止时间', '已完成'])
  expect(groups.flatMap((g) => g.rows)).toHaveLength(5)
})
