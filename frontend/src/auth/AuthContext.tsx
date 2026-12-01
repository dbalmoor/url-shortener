import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { AuthContext } from './auth-context'
import {
  authApi,
  getSessionTokens,
  setSessionTokens,
  subscribeToSession,
} from '../lib/api'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [tokens, updateTokens] = useState(getSessionTokens)

  useEffect(() => subscribeToSession(() => updateTokens(getSessionTokens())), [])

  const signIn = useCallback(async (email: string, password: string) => {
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
    <AuthContext.Provider value={{ tokens, signIn, signOut }}>
      {children}
    </AuthContext.Provider>
  )
}
