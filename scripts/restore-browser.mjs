import { chromium } from 'playwright-core'

const browser = await chromium.launch({ channel: 'chrome', headless: true })
try {
  const p = await browser.newPage({ baseURL: 'http://127.0.0.1:18080' })
  const button = name => p.getByRole('button', { name, exact: true }).first()
  await p.goto('/account')
  await p.locator('input[autocomplete=username]').fill('restorefixture')
  await p.locator('#login-password').fill('SampleJobOnly!7421')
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
} finally {
  await browser.close()
}
