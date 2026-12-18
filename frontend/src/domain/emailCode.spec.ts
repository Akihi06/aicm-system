import { expect, it, vi } from 'vitest'
import { validateEmailCode } from './emailCode'

it('distinguishes an empty verification code from an invalid one and clears the error after correction', () => {
  const setCustomValidity = vi.fn()
  const validity = { valueMissing: true, patternMismatch: false }
  const event = { currentTarget: { validity, setCustomValidity } } as unknown as Event

  validateEmailCode(event)
  expect(setCustomValidity).toHaveBeenLastCalledWith('请输入邮箱验证码')

  validity.valueMissing = false
  validity.patternMismatch = true
  validateEmailCode(event)
  expect(setCustomValidity).toHaveBeenLastCalledWith('请输入完整的 6 位验证码')

  validity.patternMismatch = false
  validateEmailCode(event)
  expect(setCustomValidity).toHaveBeenLastCalledWith('')
})
