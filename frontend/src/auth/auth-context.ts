import { createContext } from 'react'
import type { SessionTokens } from '../lib/api'

export interface AuthContextValue {
  tokens: SessionTokens | null
  isRestoring: boolean
  restoreError: string | null
  retryRestore(): Promise<void>
  signIn(email: string, password: string): Promise<void>
  signOut(): Promise<void>
}

export const AuthContext = createContext<AuthContextValue | null>(null)
