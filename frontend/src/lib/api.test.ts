import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ApiError,
  getSessionTokens,
  linksApi,
  setSessionTokens,
  type SessionTokens,
} from './api'

const initialTokens: SessionTokens = {
  accessToken: 'expired-access-token',
  refreshToken: 'refresh-token',
  tokenType: 'Bearer',
  expiresInSeconds: 900,
}

const refreshedTokens: SessionTokens = {
  accessToken: 'fresh-access-token',
  refreshToken: 'rotated-refresh-token',
  tokenType: 'Bearer',
  expiresInSeconds: 900,
}

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('API client token refresh', () => {
  beforeEach(() => {
    setSessionTokens(initialTokens)
  })

  afterEach(() => {
    setSessionTokens(null)
    vi.unstubAllGlobals()
  })

  it('refreshes once for concurrent unauthorized requests and retries both with the rotated access token', async () => {
    let refreshCalls = 0
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.endsWith('/auth/refresh')) {
        refreshCalls += 1
        return jsonResponse(refreshedTokens)
      }

      const authorization = new Headers(init?.headers).get('Authorization')
      if (authorization === 'Bearer expired-access-token') {
        return jsonResponse({ status: 401, title: 'Unauthorized' }, 401)
      }
      if (new URL(url).pathname === '/api/links') {
        return jsonResponse({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0 })
      }
      return jsonResponse({
        code: 'abc1234',
        longUrl: 'https://example.com/',
        enabled: true,
        expiresAt: null,
        clickCount: 0,
        createdAt: '2026-01-01T00:00:00Z',
      })
    })
    vi.stubGlobal('fetch', fetchMock)

    const [first, second] = await Promise.all([
      linksApi.list({ page: 0, size: 10, sort: 'createdAt,desc', query: '' }),
      linksApi.get('abc1234'),
    ])

    expect(first.content).toEqual([])
    expect(second.code).toBe('abc1234')
    expect(refreshCalls).toBe(1)
    expect(getSessionTokens()).toEqual(refreshedTokens)
    expect(fetchMock).toHaveBeenCalledTimes(5)
  })

  it('clears the session and surfaces the API problem when refresh is rejected', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      if (String(input).endsWith('/auth/refresh')) {
        return jsonResponse({ status: 401, title: 'Unauthorized', detail: 'Refresh token expired' }, 401)
      }
      return jsonResponse({ status: 401, title: 'Unauthorized' }, 401)
    })
    vi.stubGlobal('fetch', fetchMock)

    await expect(linksApi.list({ page: 0, size: 10, sort: 'createdAt,desc', query: '' })).rejects.toMatchObject({
      message: 'Refresh token expired',
      status: 401,
    } satisfies Partial<ApiError>)
    expect(getSessionTokens()).toBeNull()
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })
})
