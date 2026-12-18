export function validateEmailCode(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  const { valueMissing, patternMismatch } = input.validity
  input.setCustomValidity(
    valueMissing ? '请输入邮箱验证码' : patternMismatch ? '请输入完整的 6 位验证码' : '',
  )
}
