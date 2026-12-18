import { describe, expect, it, vi } from 'vitest'
import { createOnce } from './createOnce'

describe('creation receipts', () => {
  it('reconciles an unreadable receipt with the same key, then allows an intentional duplicate', async () => {
    const submit = createOnce()
    const send = vi.fn(async (key: string) => key).mockRejectedValueOnce(new TypeError('offline'))
    const first = await submit('one', send)
    expect(send.mock.calls[0][0]).toBe(first)
    expect(await submit('one', send)).not.toBe(first)
  })
  it('keeps the pending key until a manual retry succeeds', async () => {
    const submit = createOnce()
    const send = vi.fn(async (key: string) => key).mockRejectedValueOnce(new TypeError()).mockRejectedValueOnce(new TypeError())
    await expect(submit('one', send)).rejects.toThrow('结果尚未确定')
    await expect(submit('two', send)).rejects.toThrow('原内容')
    expect(await submit('one', send)).toBe(send.mock.calls[0][0])
  })
  it('does not retry a rejected version', async () => {
    const send = vi.fn().mockRejectedValue(new Error('conflict'))
    await expect(createOnce()('one', send)).rejects.toThrow('conflict')
    expect(send).toHaveBeenCalledOnce()
  })
})
