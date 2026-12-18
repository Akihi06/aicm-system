import { describe, expect, it, vi, afterEach } from 'vitest'
import { confirmProgress, fromSteps, personalSteps, progressInput } from './progress'
import { steps } from '../api/privateTasks'
import { confirmAction } from './confirmAction'

vi.mock('../api/privateTasks',()=>({steps:vi.fn()}))
vi.mock('./confirmAction',()=>({confirmAction:vi.fn()}))

const row={id:'a',title:'报告',version:0,done:false}
const rows=[row,{...row,id:'b',assignee:'me',done:true},{...row,id:'c',assignee:'others'}]
describe('personal progress',()=>{
  afterEach(()=>vi.clearAllMocks())
  it('includes own and common steps only',()=>{
    expect(fromSteps(personalSteps(rows,'me'))).toBe(50)
    expect(fromSteps(rows)).toBe(33)
    expect(fromSteps([])).toBe(0)
  })
  it('lets the server calculate automatic values',()=>{
    expect(progressInput('STEPS',90)).toEqual({progressMode:'STEPS'})
    expect(progressInput('MANUAL',0)).toEqual({progressMode:'MANUAL',progressPercent:0})
  })
  it('cancellation does not authorize completion',async()=>{
    vi.mocked(steps).mockResolvedValue(rows)
    vi.mocked(confirmAction).mockResolvedValueOnce(false).mockResolvedValueOnce(true)
    expect(await confirmProgress(100,'task',true,'me')).toBeNull()
    expect(await confirmProgress(progressInput('SIMPLE',100),'task',true,'me'))
      .toEqual({progressMode:'SIMPLE',progressPercent:100,confirmIncomplete:true})
  })
  it('another member’s unfinished steps do not block me',async()=>{
    vi.mocked(steps).mockResolvedValue(rows.slice(1))
    expect(await confirmProgress(100,'task',true,'me')).toBe(100)
    expect(confirmAction).not.toHaveBeenCalled()
  })
})
