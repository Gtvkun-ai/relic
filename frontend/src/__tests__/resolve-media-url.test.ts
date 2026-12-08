import { describe, expect, it } from 'vitest'
import { resolveMediaUrl } from '../api-catalog'

describe('resolveMediaUrl', () => {
  const base = 'https://api.relic.local/'

  it('returns null for null or empty input', () => {
    expect(resolveMediaUrl(base, null)).toBeNull()
    expect(resolveMediaUrl(base, undefined)).toBeNull()
    expect(resolveMediaUrl(base, '')).toBeNull()
  })

  it('passes absolute http(s) and data URLs through unchanged', () => {
    expect(resolveMediaUrl(base, 'https://cdn.example.com/x.png')).toBe('https://cdn.example.com/x.png')
    expect(resolveMediaUrl(base, 'http://cdn.example.com/x.png')).toBe('http://cdn.example.com/x.png')
    expect(resolveMediaUrl(base, 'data:image/png;base64,AAAA')).toBe('data:image/png;base64,AAAA')
  })

  it('prefixes /uploads paths with the trimmed base', () => {
    expect(resolveMediaUrl(base, '/uploads/poster.png')).toBe('https://api.relic.local/uploads/poster.png')
    expect(resolveMediaUrl('https://api.relic.local///', '/uploads/poster.png'))
      .toBe('https://api.relic.local/uploads/poster.png')
  })
})
