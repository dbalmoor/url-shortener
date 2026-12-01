import { createContext } from 'react'
import type { SessionTokens } from '../lib/api'

export interface AuthContextValue {
  tokens: SessionTokens | null
  signIn(email: string, password: string): Promise<void>
  signOut(): Promise<void>
}

export const AuthContext = createContext<AuthContextValue | null>(null)
