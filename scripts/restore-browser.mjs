import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { chromium } from 'playwright-core'

const browser = await chromium.launch({ channel: 'chrome', headless: true })
try {
  const baseURL = 'http://127.0.0.1:18080'
  const login = { username: 'restorefixture', password: 'SampleJobOnly!7421' }
  const p = await browser.newPage({ baseURL })
  const button = name => p.getByRole('button', { name, exact: true }).first()
  await p.goto('/account')
  await p.locator('input[autocomplete=username]').fill(login.username)
  await p.locator('#login-password').fill(login.password)
  await p.locator('form:has(#login-password) button[type=submit]').click()
  await button('恢复后修改').waitFor()
  await p.getByRole('button', { name: /新建私人事项/ }).click()
  await p.getByPlaceholder('需要完成什么？').fill('换机后新建')
  await button('创建事项').click()
  await button('换机后新建').waitFor()
  await p.goto('/collaboration')
  await p.getByRole('heading', { name: '异机验收空间' }).waitFor()
  await p.goto('/ai')
  await p.getByRole('heading', { name: '智能录入' }).waitFor()
  console.log('Restored browser session passed login, create, space and AI page.')

  // An intentional navigation still protects edits. A rejected session must not.
  await p.goto('/tasks')
  const slider = p.locator('.private-progress input[type=range]:enabled').first()
  const progress = button('调整进度和查看记录 · 换机后新建')
  await slider.press('ArrowRight')
  await progress.getByText('1%', { exact: true }).waitFor()
  await p.reload()
  await progress.getByText('1%', { exact: true }).waitFor()
  const track = await slider.boundingBox()
  const y = track.y + track.height / 2
  await p.mouse.move(track.x + 10, y)
  await p.mouse.down()
  await p.mouse.move(track.x + track.width / 2, y, { steps: 10 })
  await p.mouse.up()
  await progress.getByText('50%', { exact: true }).waitFor()
  await p.reload()
  await progress.getByText('50%', { exact: true }).waitFor()
  console.log('Keyboard and drag progress persisted after reload.')
  await button('更多操作 换机后新建').click()
  await button('编辑事项').click()
  const title = p.getByPlaceholder('需要完成什么？')
  await title.fill('过期会话不能写入')
  await button('取消').click()
  await p.locator('dialog.confirm-action[open] button[value=cancel]').click()
  assert.equal(await title.inputValue(), '过期会话不能写入')

  const other = await browser.newContext({ baseURL })
  const csrf = async () => {
    const response = await other.request.get('/api/v1/csrf')
    return { 'X-CSRF-TOKEN': (await response.json()).data.token }
  }
  const signedIn = await other.request.post('/api/v1/sessions', {
    headers: await csrf(), data: login,
  })
  assert(signedIn.ok())
  const next = randomUUID()
  const changed = await other.request.put('/api/v1/accounts/current/password', {
    headers: await csrf(),
    data: { oldPassword: login.password, newPassword: next, newPasswordConfirmation: next },
  })
  assert(changed.ok())
  const save = p.waitForResponse(r => r.request().method() === 'PATCH' && r.url().includes('/private-tasks/'))
  await button('保存修改').click()
  assert.equal((await save).status(), 401)
  await p.locator('#login-password').waitFor()
  await p.getByText(/登录已失效.*未保存/).waitFor()
  assert.equal(await p.locator('dialog[open]').count(), 0)
  await p.locator('input[autocomplete=username]').fill(login.username)
  await p.locator('#login-password').fill(next)
  await p.locator('form:has(#login-password) button[type=submit]').click()
  await button('换机后新建').waitFor()
  await other.close()
  console.log('Expired edit rejected, redirected and original task preserved.')
} finally {
  await browser.close()
}
