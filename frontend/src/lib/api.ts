export interface SessionTokens {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresInSeconds: number
}

export interface LinkItem {
  code: string
  longUrl: string
  enabled: boolean
  expiresAt: string | null
  clickCount: number
  createdAt: string
}

export interface LinkPage {
  content: LinkItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface LinkStats {
  from: string
  to: string
  totalClicks: number
  daily: Array<{ day: string; clicks: number }>
  referrers: Array<{ name: string; clicks: number }>
  browsers: Array<{ name: string; clicks: number }>
  devices: Array<{ name: string; clicks: number }>
}

export interface CreateLinkInput {
  longUrl: string
  alias?: string
  expiresAt?: string
}

export class ApiError extends Error {
  readonly status: number
  readonly title?: string

  constructor(
    message: string,
    status: number,
    title?: string,
  ) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.title = title
  }
}

const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080').replace(/\/+$/, '')
const refreshTokenStorageKey = 'linkly.refreshToken'
const sessionListeners = new Set<() => void>()
const wakeListeners = new Set<() => void>()
let sessionTokens: SessionTokens | null = null
let refreshRequest: Promise<SessionTokens> | null = null
let firstRequestStarted = false
let firstRequestCompleted = false
let wakingUp = false

export function getShortLinkUrl(code: string) {
  return `${apiBaseUrl}/${encodeURIComponent(code)}`
}

export function getSessionTokens() {
  return sessionTokens
}

export function setSessionTokens(tokens: SessionTokens | null) {
  sessionTokens = tokens
  if (tokens) {
    sessionStorage.setItem(refreshTokenStorageKey, tokens.refreshToken)
  } else {
    sessionStorage.removeItem(refreshTokenStorageKey)
  }
  sessionListeners.forEach((listener) => listener())
}

export async function restoreSession(): Promise<SessionTokens | null> {
  const refreshToken = sessionStorage.getItem(refreshTokenStorageKey)
  if (!refreshToken) {
    return null
  }

  try {
    return await refreshSession()
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      return null
    }
    throw error
  }
}

export function subscribeToSession(listener: () => void) {
  sessionListeners.add(listener)
  return () => {
    sessionListeners.delete(listener)
  }
}

export function getWakingUpState() {
  return wakingUp
}

export function subscribeToWakingUp(listener: () => void) {
  wakeListeners.add(listener)
  return () => {
    wakeListeners.delete(listener)
  }
}

async function send(
  path: string,
  init: RequestInit,
  authenticated: boolean,
  retriedAfterRefresh = false,
): Promise<Response> {
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  if (init.body && !(init.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json')
  }

  if (authenticated && sessionTokens) {
    headers.set('Authorization', `Bearer ${sessionTokens.accessToken}`)
  }

  const firstCall = !firstRequestStarted
  if (firstCall) {
    firstRequestStarted = true
  }
  const wakeTimer = firstCall
    ? window.setTimeout(() => {
        if (!firstRequestCompleted) {
          wakingUp = true
          wakeListeners.forEach((listener) => listener())
        }
      }, 3000)
    : undefined

  let response: Response
  try {
    response = await fetch(`${apiBaseUrl}${path}`, { ...init, headers })
  } finally {
    if (firstCall) {
      firstRequestCompleted = true
      if (wakeTimer !== undefined) {
        window.clearTimeout(wakeTimer)
      }
      if (wakingUp) {
        wakingUp = false
        wakeListeners.forEach((listener) => listener())
      }
    }
  }

  if (response.status === 401 && authenticated && !retriedAfterRefresh && sessionTokens?.refreshToken) {
    await refreshSession()
    return send(path, init, authenticated, true)
  }

  if (response.status === 401 && authenticated && retriedAfterRefresh) {
    setSessionTokens(null)
  }

  return response
}

async function refreshSession(): Promise<SessionTokens> {
  if (refreshRequest) {
    return refreshRequest
  }

  const refreshToken = sessionTokens?.refreshToken ?? sessionStorage.getItem(refreshTokenStorageKey)
  if (!refreshToken) {
    throw new ApiError('Your session has expired. Please sign in again.', 401)
  }

  refreshRequest = (async () => {
    const response = await fetch(`${apiBaseUrl}/auth/refresh`, {
      method: 'POST',
      headers: {
        Accept: 'application/json',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ refreshToken }),
    })
    if (!response.ok) {
      const error = await readApiError(response)
      if (response.status === 401) {
        setSessionTokens(null)
      }
      throw error
    }
    const tokens = (await response.json()) as SessionTokens
    setSessionTokens(tokens)
    return tokens
  })()

  try {
    return await refreshRequest
  } finally {
    refreshRequest = null
  }
}

async function readApiError(response: Response): Promise<ApiError> {
  const problem = (await response.json().catch(() => null)) as
    | { detail?: string; title?: string; message?: string }
    | null
  const title = problem?.title
  const message = problem?.detail || problem?.message || title || `Request failed (${response.status})`
  return new ApiError(message, response.status, title)
}

async function requestJson<T>(
  path: string,
  method: string,
  body?: unknown,
  authenticated = true,
): Promise<T> {
  const response = await send(
    path,
    {
      method,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    },
    authenticated,
  )

  if (!response.ok) {
    throw await readApiError(response)
  }
  return (await response.json()) as T
}

async function requestVoid(
  path: string,
  method: string,
  body?: unknown,
  authenticated = true,
): Promise<void> {
  const response = await send(
    path,
    {
      method,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    },
    authenticated,
  )
  if (!response.ok) {
    throw await readApiError(response)
  }
}

export const authApi = {
  register(email: string, password: string) {
    return requestJson<{ id: number; email: string }>('/auth/register', 'POST', { email, password }, false)
  },
  login(email: string, password: string) {
    return requestJson<SessionTokens>('/auth/login', 'POST', { email, password }, false)
  },
  logout(refreshToken: string) {
    return requestVoid('/auth/logout', 'POST', { refreshToken }, false)
  },
}

export const linksApi = {
  list(params: { page: number; size: number; sort: string; query: string }) {
    const search = new URLSearchParams({
      page: String(params.page),
      size: String(params.size),
      sort: params.sort,
    })
    if (params.query.trim()) {
      search.set('q', params.query.trim())
    }
    return requestJson<LinkPage>(`/api/links?${search.toString()}`, 'GET')
  },
  get(code: string) {
    return requestJson<LinkItem>(`/api/links/${encodeURIComponent(code)}`, 'GET')
  },
  create(input: CreateLinkInput) {
    return requestJson<LinkItem>('/api/links', 'POST', input)
  },
  stats(code: string, from: string, to: string) {
    const search = new URLSearchParams({ from, to })
    return requestJson<LinkStats>(
      `/api/links/${encodeURIComponent(code)}/stats?${search.toString()}`,
      'GET',
    )
  },
  delete(code: string) {
    return requestVoid(`/api/links/${encodeURIComponent(code)}`, 'DELETE')
  },
}
