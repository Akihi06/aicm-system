import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createHmac, randomUUID } from 'node:crypto'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'

const source = readFileSync(new URL('./Code.gs', import.meta.url), 'utf8')
const key = 'a'.repeat(48)
const mac = (data, secret) => createHmac('sha256', secret).update(data).digest()
function relay() {
  const sent = []
  const props = new Map([['AICM_MAIL_SECRET', key]])
  const context = vm.createContext({
    PropertiesService: { getScriptProperties: () => ({
      getProperty: k => props.get(k), setProperty: (k, v) => props.set(k, v),
    }) },
    LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
    Utilities: { computeHmacSha256Signature: mac, base64Encode: bytes => bytes.toString('base64'), Charset: { UTF_8: 'utf8' } },
    MailApp: { sendEmail: (...args) => sent.push(args) },
    ContentService: { createTextOutput: text => text },
  })
  vm.runInContext(source, context)
  function send(overrides = {}, secret = key) {
    const payload = JSON.stringify({ time: Math.floor(Date.now()/1000), nonce: randomUUID(), to: 'qa@example.test',
      purpose: 'BIND', code: '012345', ...overrides })
    const signature = mac(payload, secret).toString('base64')
    return context.doPost({ postData: { contents: JSON.stringify({ payload, signature }) } })
  }
  return { send, sent, props }
}

test('fixed verification templates, purpose separation and no plaintext history', () => {
  const { send, sent, props } = relay()
  assert.equal(send({ subject: 'ignored', body: 'ignored' }), 'AICM_SENT')
  assert.equal(send(), 'AICM_REJECTED')
  assert.equal(send({ purpose: 'RESET' }), 'AICM_SENT')
  assert.equal(sent.length, 2)
  assert.equal(sent[0][1], 'AICM 绑定邮箱验证码')
  assert.match(sent[0][2], /012345/)
  assert.equal(sent[1][1], 'AICM 重置密码验证码')
  assert.doesNotMatch(props.get('AICM_LIMIT'), /@example.test/)
})
test('reject invalid signatures, stale requests, injection and replay', () => {
  const { send, sent, props } = relay()
  assert.equal(send({}, 'other'), 'AICM_REJECTED')
  for (const bad of [{ time: 1 }, { purpose: 'CUSTOM' }, { code: 'Hello!' },
    { to: 'a@example.test,b@example.test' }, { to: 'a@example.test\r\nBcc: test@example.test' }]) {
    assert.equal(send(bad), 'AICM_REJECTED')
  }
  const nonce = randomUUID()
  assert.equal(send({ nonce }), 'AICM_SENT')
  assert.equal(send({ nonce, purpose: 'RESET' }), 'AICM_REJECTED')
  props.delete('AICM_MAIL_SECRET')
  assert.equal(send({ purpose: 'RESET' }), 'AICM_REJECTED')
  assert.equal(sent.length, 1)
})
test('rolling quota applies across addresses and stays within property limit', () => {
  const {send, props} = relay()
  for (let i = 0; i < 60; i++) assert.equal(send({to: i + '@example.test'}), 'AICM_SENT')
  assert.equal(send(), 'AICM_REJECTED')
  assert.ok(props.get('AICM_LIMIT').length < 9000)
})

test('reminders use a fixed template and preserve the verification channel', () => {
  const {send, sent} = relay()
  const reminder = {purpose: 'REMINDER', code: '000000', body: 'private_title'}
  assert.equal(send({...reminder, code: '012345'}), 'AICM_REJECTED')
  assert.equal(send(reminder), 'AICM_SENT')
  assert.equal(sent[0][1], 'AICM 事项提醒')
  assert.doesNotMatch(sent[0][2], /private_title|000000/)
  assert.equal(send(reminder), 'AICM_REJECTED')
  assert.equal(send({purpose: 'RESET'}), 'AICM_SENT')
})

test('optional digest uses only bounded signed fields, without retaining titles', () => {
  const {send, sent, props} = relay()
  props.set('AICM_PUBLIC_URL', 'https://team.example.org/')
  const item = {title:'课程报告', deadline:'2027-01-01 18:00', relative:'剩余 2 小时'}
  const mail = items => send({purpose:'REMINDER', code:'000000', digest:{items,more:2}})
  for (const bad of [{title:'X\nY'}, {title:'a.test'}, {relative:'other'}, {deadline:'tomorrow'}])
    assert.equal(mail([{...item,...bad}]), 'AICM_REJECTED')
  assert.equal(mail(Array(9).fill(item)), 'AICM_REJECTED')
  assert.equal(mail([item,{...item,relative:'已逾期不足 1 分钟'}]),'AICM_SENT')
  assert.equal(sent[0][1],'AICM 事项提醒')
  assert.match(sent[0][2],/课程报告」\n截止 2027-01-01 18:00 · 剩余 2 小时/)
  assert.match(sent[0][2],/另有 2 项/)
  assert.match(sent[0][2],/https:\/\/team\.example\.org\/notifications$/)
  assert.doesNotMatch(props.get('AICM_LIMIT'),/课程报告/)
})

test('date-only deadlines and long overdue intervals match ReminderDigest', () => {
  const {send, sent} = relay()
  const line = {title:'演示作业', deadline:'2027-01-01 当天截止', relative:'剩余 2 小时'}
  const mail = items => send({purpose:'REMINDER', code:'000000', digest:{items,more:0}})
  for (const bad of [{deadline:'2027-01-01 当天截止并转发'}, {deadline:'2027-01-01 25:60'},
    {relative:'已逾期 200 小时 60 分钟'}, {relative:'剩余 2 小时\n其他内容'}])
    assert.equal(mail([{...line,...bad}]), 'AICM_REJECTED')
  assert.equal(sent.length, 0)
  assert.equal(mail([line, {...line,deadline:'2026-12-01 13:00',relative:'已逾期 128 小时 5 分钟'}]), 'AICM_SENT')
  assert.match(sent[0][2], /2027-01-01 当天截止 · 剩余 2 小时/)
  assert.match(sent[0][2], /已逾期 128 小时 5 分钟/)
  assert.doesNotMatch(sent[0][2], /https:\/\//)
})
