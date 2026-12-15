import { describe, expect, it } from 'vitest'
import { imageProblem, pastedScreenshot } from './noticeImage'

describe('notice screenshot', () => {
  const png = new File(['png'], 'clipboard.png', { type: 'image/png' })
  const text = new File(['notice'], 'note.txt', { type: 'text/plain' })
  const files = (items: File[]) => items as unknown as FileList
  it('keeps normal paste and edits in other fields untouched', () => {
    expect(pastedScreenshot(undefined, false)).toBeUndefined()
    expect(pastedScreenshot(files([text]), false)).toBeUndefined()
    expect(pastedScreenshot(files([png]), true)).toBeUndefined()
  })
  it('picks a clipboard image next to other formats', () => {
    expect(pastedScreenshot(files([text, png]), false)).toBe(png)
    expect(imageProblem(png)).toBe('')
  })
  it('validates formats, zero length and the inclusive 5 MB limit', () => {
    expect(imageProblem(text)).toContain('PNG')
    expect(imageProblem({type:'image/png', size:0})).toContain('为空')
    expect(imageProblem({type:'image/jpeg', size:5242880})).toBe('')
    expect(imageProblem({type:'image/png', size:5242881})).toContain('超过')
  })
})
