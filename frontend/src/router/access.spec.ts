import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import router from './index'
import { getCurrentAccount } from '../api/account'
import { getRole } from '../api/governance'

vi.mock('vue-router', async importOriginal => {
  const actual = await importOriginal<typeof import('vue-router')>()
  return { ...actual, createWebHistory: actual.createMemoryHistory }
})
vi.mock('../api/account', () => ({ getCurrentAccount: vi.fn() }))
vi.mock('../api/governance', () => ({ getRole: vi.fn() }))

describe('工作台访问权限', () => {
  beforeEach(async () => {
    setActivePinia(createPinia())
    vi.mocked(getCurrentAccount).mockRejectedValue(new Error('未登录'))
    await router.replace('/account')
  })
  it('匿名访问管理页面时先登录', async () => {
    await router.push('/admin/appeals')
    expect(router.currentRoute.value.path).toBe('/account')
  })
  it('普通用户访问管理页面时回到自己的事项', async () => {
    vi.mocked(getCurrentAccount).mockResolvedValue({ data:{id:'1',username:'alice'}, traceId:'test' })
    vi.mocked(getRole).mockResolvedValue({systemAdmin:false, superAdmin:false})
    await router.push('/admin/status')
    expect(router.currentRoute.value.path).toBe('/tasks')
    await router.push('/admin/invitations')
    expect(router.currentRoute.value.path).toBe('/tasks')
    await router.push('/notifications')
    expect(router.currentRoute.value.path).toBe('/notifications')
  })
  it('系统管理员只进入管理工作台和账号设置', async () => {
    vi.mocked(getCurrentAccount).mockResolvedValue({ data:{id:'2',username:'admin'}, traceId:'test' })
    vi.mocked(getRole).mockResolvedValue({systemAdmin:true, superAdmin:false})
    await router.push('/tasks')
    expect(router.currentRoute.value.path).toBe('/admin')
    await router.push('/admin/appeals')
    expect(router.currentRoute.value.path).toBe('/admin/appeals')
    await router.push('/admin/invitations')
    expect(router.currentRoute.value.path).toBe('/admin')
    await router.push('/admin/accounts')
    expect(router.currentRoute.value.path).toBe('/admin')
    await router.push('/admin/history')
    expect(router.currentRoute.value.path).toBe('/admin/history')
    await router.push('/account')
    expect(router.currentRoute.value.path).toBe('/account')
  })
  it('超级管理员保留审核权限并可进入管理员管理', async () => {
    vi.mocked(getCurrentAccount).mockResolvedValue({ data:{id:'3',username:'owner'}, traceId:'test' })
    vi.mocked(getRole).mockResolvedValue({ systemAdmin:true, superAdmin:true })
    for (const path of ['/admin', '/admin/appeals', '/admin/history', '/admin/status', '/admin/accounts']) {
      await router.push(path)
      expect(router.currentRoute.value.path).toBe(path)
    }
    await router.push('/admin/invitations')
    expect(router.currentRoute.value.path).toBe('/admin/accounts')
    await router.push('/tasks')
    expect(router.currentRoute.value.path).toBe('/admin')
  })
})
