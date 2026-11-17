import { describe, expect, it } from 'vitest'
import { moduleCatalog } from './moduleCatalog'

describe('AICM module catalog', () => {
  it('keeps the eight modules from the design baseline', () => {
    expect(moduleCatalog).toHaveLength(8)
    expect(moduleCatalog.map((module) => module.code)).toEqual(
      Array.from({ length: 8 }, (_, index) => `AICM-${index + 1}`),
    )
  })
})

