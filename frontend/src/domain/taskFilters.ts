import type { MyTask } from '../api/privateTasks'

export const views = {
  all: '全部',
  pending: '待完成',
  overdue: '已逾期',
  today: '今天剩余',
  upcoming: '未来 7 天',
  done: '已完成',
}
export type TaskView = keyof typeof views
export function day(ms: number) {
  // Match the server's Asia/Shanghai date filters, independent of the device zone.
  return new Date(ms + 8 * 3600000).toISOString().slice(0, 10)
}
export function matchesView(task: MyTask, view: TaskView, now: number) {
  if (view === 'all') return true
  if (view === 'done') return task.status === 'COMPLETED'
  if (task.status === 'COMPLETED') return false
  if (view === 'pending') return true
  if (!task.dueAt) return false
  const due = Date.parse(task.dueAt)
  if (view === 'overdue') return due < now
  if (view === 'today') return due >= now && day(due) === day(now)
  return day(due) > day(now) && day(due) <= day(now + 7 * 86400000)
}
export function matchesFilters(
  task: MyTask,
  filters: { keyword: string; status: string; dueFrom: string; dueTo: string },
  source: string,
) {
  if (source && task.source !== source) return false
  if (filters.status && filters.status !== task.status) return false
  const date = task.dueAt && day(Date.parse(task.dueAt))
  if (filters.dueFrom && (!date || date < filters.dueFrom)) return false
  if (filters.dueTo && (!date || date > filters.dueTo)) return false
  return [task.title, task.requirement, task.spaceName].some((v) =>
    v?.toLowerCase().includes(filters.keyword.trim().toLowerCase()),
  )
}

/** Group a due-date sorted list, keeping completed items out of overdue groups. */
export function agendaGroups(items: MyTask[], now: number) {
  const groups = new Map(
    ['已逾期', '今天', '明天', '未来 7 天内', '更晚', '无截止时间', '已完成'].map(
      (label) => [label, [] as MyTask[]] as const,
    ),
  )
  for (const item of items) {
    const date = item.dueAt && day(Date.parse(item.dueAt))
    const label =
      item.status === 'COMPLETED'
        ? '已完成'
        : !date
          ? '无截止时间'
          : matchesView(item, 'overdue', now)
            ? '已逾期'
            : date === day(now)
              ? '今天'
              : date === day(now + 86400000)
                ? '明天'
                : matchesView(item, 'upcoming', now)
                  ? '未来 7 天内'
                  : '更晚'
    groups.get(label)!.push(item)
  }
  return [...groups].filter(([, rows]) => rows.length).map(([label, rows]) => ({ label, rows }))
}
