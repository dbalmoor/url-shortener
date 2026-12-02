import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { AuthContext } from './auth-context'
import {
  authApi,
  getSessionTokens,
  restoreSession,
  setSessionTokens,
  subscribeToSession,
} from '../lib/api'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [tokens, updateTokens] = useState(getSessionTokens)
  const [isRestoring, setIsRestoring] = useState(true)
  const [restoreError, setRestoreError] = useState<string | null>(null)

  const retryRestore = useCallback(async () => {
    setIsRestoring(true)
    setRestoreError(null)
    try {
      await restoreSession()
    } catch (error) {
      setRestoreError(error instanceof Error ? error.message : 'Could not restore your session.')
    } finally {
      setIsRestoring(false)
    }
  }, [])

  useEffect(() => {
    let active = true
    const unsubscribe = subscribeToSession(() => updateTokens(getSessionTokens()))
    void restoreSession().then(
      () => {
        if (active) {
          setIsRestoring(false)
        }
      },
      (error: unknown) => {
        if (active) {
          setRestoreError(error instanceof Error ? error.message : 'Could not restore your session.')
          setIsRestoring(false)
        }
      },
    )
    return () => {
      active = false
      unsubscribe()
    }
  }, [])

  const signIn = useCallback(async (email: string, password: string) => {
    setRestoreError(null)
    setSessionTokens(await authApi.login(email, password))
  }, [])

  const signOut = useCallback(async () => {
    const refreshToken = getSessionTokens()?.refreshToken
    try {
      if (refreshToken) {
        await authApi.logout(refreshToken)
      }
    } finally {
      setSessionTokens(null)
    }
  }, [])

  return (
    <AuthContext.Provider value={{ tokens, isRestoring, restoreError, retryRestore, signIn, signOut }}>
      {children}
    </AuthContext.Provider>
  )
}
