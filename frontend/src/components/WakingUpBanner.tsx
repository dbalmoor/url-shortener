import { useSyncExternalStore } from 'react'
import { getWakingUpState, subscribeToWakingUp } from '../lib/api'

export function WakingUpBanner() {
  const isWakingUp = useSyncExternalStore(subscribeToWakingUp, getWakingUpState)

  if (!isWakingUp) {
    return null
  }

  return (
    <div
      role="status"
      className="fixed inset-x-0 top-0 z-[100] flex items-center justify-center gap-3 bg-lime px-4 py-3 text-center text-sm font-semibold text-ink-950 shadow-xl"
    >
      <span className="h-2 w-2 animate-pulse rounded-full bg-ink-950" />
      Waking up the server — this can take up to a minute.
    </div>
  )
}
