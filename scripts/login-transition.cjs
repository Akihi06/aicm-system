// Run with Node, playwright-core and Chrome after building frontend/dist.
// Set AICM_TEST_URL to exercise an existing loopback server instead.
const assert = require('node:assert/strict')
const path = require('node:path')
const { chromium } = require('playwright-core')
const baseURL = process.env.AICM_TEST_URL || 'http://127.0.0.1:34720'
const dist = path.resolve(__dirname, '../frontend/dist', process.env.AICM_TEST_BUILD || '.')
assert.equal(new URL(baseURL).hostname, '127.0.0.1')

async function check(browser, { admin = false, mobile = false, reset = false, next = '' }) {
  const page = await browser.newPage({ baseURL, viewport: mobile ? { width: 360, height: 760 } : { width: 1366, height: 800 } })
  page.setDefaultTimeout(10000)
  if (!process.env.AICM_TEST_URL) {
    await page.route('**/*', route => {
      const req = route.request()
      const url = new URL(req.url())
      if (url.origin !== new URL(baseURL).origin) return route.abort()
      if (req.isNavigationRequest()) return route.fulfill({ path: path.join(dist, 'index.html') })
      return route.fulfill({ path: path.join(dist, url.pathname) })
    })
  }
  const user = { username: 'test_member', id: 'fixture-1' }
  const errors = []
  page.on('pageerror', e => errors.push(e.message))
  let signedIn = false, attempts = 0, release
  const pending = new Promise(resolve => { release = resolve })
  await page.route('**/api/**', async route => {
    const req = route.request()
    const path = new URL(req.url()).pathname.replace('/api/v1/', '')
    const ok = data => route.fulfill({ json: { data } })
    if (path === 'sessions/current') {
      if (req.method() === 'DELETE') { signedIn = false; return ok({ loggedOut: true }) }
      if (!signedIn) return route.fulfill({ status: 401, json: { message: '请登录' } })
      await pending
      return ok(user)
    }
    if (path === 'csrf') return ok({ token: 'fixture', emailEnabled: false })
    if (path === 'accounts/password-resets') return ok({ recoveryCode: 'fixture-only', recoveryCodeNotice: '测试' })
    if (path === 'sessions') {
      attempts++
      if (req.postDataJSON().password === 'bad') return route.fulfill({ status: 401, json: { message: '用户名或密码错误' } })
      signedIn = true
      return ok(user)
    }
    if (path === 'governance/me') return ok({ systemAdmin: admin, superAdmin: admin })
    if (path === 'accounts/current/email') return ok({ enabled: false })
    if (path === 'notifications/unread-count') return ok(0)
    return ok({ items: [], total: 0, unreadCount: 0 })
  })
  try {
    await page.goto('/account' + (next ? '?next=' + encodeURIComponent(next) : ''))
    const login = page.locator('#login-password')
    const submit = page.locator('form:has(#login-password) button[type=submit]')
    await page.locator('[autocomplete=username]').fill(user.username)
    if (reset) {
      await page.getByText('忘记密码？').click()
      await page.locator('input[autocomplete=off]').fill('fixture-recovery-code')
      await page.locator('#reset-password').fill('NewExampleOnly-2026')
      await page.locator('#reset-password-confirmation').fill('NewExampleOnly-2026')
      await page.getByRole('button', { name: '重置密码', exact: true }).click()
      await page.getByText('我已保存，返回登录').click()
    }
    await login.fill('bad')
    await submit.click()
    await page.getByRole('alert').waitFor()
    assert.equal(await page.locator('.mast').count(), 0)
    await page.evaluate(() => {
      window.mixedLogin = false
      new MutationObserver(() => {
        if (document.querySelector('.mast') && document.querySelector('.auth-tabs, #login-password'))
          window.mixedLogin = true
      }).observe(document.body, { childList: true, subtree: true })
    })
    await login.fill('NewExampleOnly-2026')
    await submit.click()
    await page.locator('.mast').waitFor()
    await page.waitForTimeout(1200)
    assert.equal(await page.evaluate(() => window.mixedLogin), false, 'Logged-in header and login form are visible together')
    assert.equal(await page.locator('.auth-card, .auth-tabs, #login-password').count(), 0)
    assert.equal(await page.locator('main[role=status]').count(), 1)
    assert.equal(attempts, 2)
    release()
    await page.waitForURL(next || (admin ? '/admin' : '/tasks'))
    await page.locator('.mast-user a').click()
    await page.locator('.change-settings').waitFor({ state: 'attached' })
    await page.locator('.mast-user button').click()
    await login.waitFor()
    assert.equal(await page.locator('.mast').count(), 0)
    assert.deepEqual(errors, [])
    console.log('PASS', { admin, mobile, reset, next })
  } finally {
    release()
    await page.close()
  }
}

;(async () => {
  const browser = await chromium.launch({ channel: 'chrome', headless: true })
  try {
    await Promise.all([check(browser, {}), check(browser, { reset: true }), check(browser, { admin: true }),
      check(browser, { mobile: true, next: '/notifications' })])
  } finally {
    await browser.close()
  }
})().catch(err => { console.error(err); process.exitCode = 1 })
