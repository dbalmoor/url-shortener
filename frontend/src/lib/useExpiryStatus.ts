import { useSyncExternalStore } from 'react'

let currentTime = Date.now()
let timer: number | undefined
const listeners = new Set<() => void>()

function subscribe(listener: () => void) {
  listeners.add(listener)
  if (timer === undefined) {
    timer = window.setInterval(() => {
      currentTime = Date.now()
      listeners.forEach((notify) => notify())
    }, 60_000)
  }

  return () => {
    listeners.delete(listener)
    if (listeners.size === 0 && timer !== undefined) {
      window.clearInterval(timer)
      timer = undefined
    }
  }
}

function getCurrentTime() {
  return currentTime
}

export function useExpiryStatus(expiresAt: string | null) {
  const now = useSyncExternalStore(subscribe, getCurrentTime)
  return expiresAt !== null && new Date(expiresAt).getTime() <= now
}
