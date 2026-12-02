import { render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from './AuthContext'
import { setSessionTokens } from '../lib/api'
import { useAuth } from './useAuth'

function SessionStatus() {
  const { tokens, isRestoring, restoreError } = useAuth()

  if (isRestoring) {
    return <p role="status">Restoring session</p>
  }
  if (restoreError) {
    return <p role="alert">{restoreError}</p>
  }
  return <p>{tokens ? 'Signed in' : 'Signed out'}</p>
}

describe('AuthProvider session restoration', () => {
  beforeEach(() => {
    sessionStorage.clear()
  })

  afterEach(() => {
    setSessionTokens(null)
    sessionStorage.clear()
    vi.unstubAllGlobals()
  })

  it('restores the saved refresh session before reporting the user as signed in', async () => {
    sessionStorage.setItem('linkly.refreshToken', 'stored-refresh-token')
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({
      accessToken: 'restored-access-token',
      refreshToken: 'rotated-refresh-token',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
    }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })))

    render(
      <AuthProvider>
        <SessionStatus />
      </AuthProvider>,
    )

    expect(screen.getByRole('status')).toHaveTextContent('Restoring session')
    expect(await screen.findByText('Signed in')).toBeInTheDocument()
    expect(sessionStorage.getItem('linkly.refreshToken')).toBe('rotated-refresh-token')
  })

  it('surfaces a temporary restore failure without discarding the saved refresh token', async () => {
    sessionStorage.setItem('linkly.refreshToken', 'stored-refresh-token')
    vi.stubGlobal('fetch', vi.fn(async () => new Response(
      JSON.stringify({ status: 503, title: 'Unavailable', detail: 'Try again later' }),
      { status: 503, headers: { 'Content-Type': 'application/json' } },
    )))

    render(
      <AuthProvider>
        <SessionStatus />
      </AuthProvider>,
    )

    expect(await screen.findByRole('alert')).toHaveTextContent('Try again later')
    expect(sessionStorage.getItem('linkly.refreshToken')).toBe('stored-refresh-token')
  })
})
