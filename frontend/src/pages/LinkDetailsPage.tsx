import { useQuery } from '@tanstack/react-query'
import {
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { Icon } from '../components/Icon'
import { ApiError, linksApi } from '../lib/api'
import { useExpiryStatus } from '../lib/useExpiryStatus'

function isoDate(date: Date) {
  return date.toISOString().slice(0, 10)
}

function dateRange(days: number) {
  const to = new Date()
  const from = new Date(to)
  from.setUTCDate(from.getUTCDate() - (days - 1))
  return { from: isoDate(from), to: isoDate(to) }
}

function LinkStatus({ enabled, expiresAt }: { enabled: boolean; expiresAt: string | null }) {
  const expired = useExpiryStatus(expiresAt)
  const label = !enabled ? 'Paused' : expired ? 'Expired' : 'Live'
  const style = label === 'Live'
    ? 'border-lime/20 bg-lime/[0.07] text-lime'
    : 'border-coral/20 bg-coral/[0.08] text-coral'
  return (
    <span className={`inline-flex items-center gap-2 rounded-full border px-3 py-1.5 text-[10px] font-semibold uppercase tracking-wide ${style}`}>
      <span className="h-1.5 w-1.5 rounded-full bg-current" />
      {label}
    </span>
  )
}

function ChartTooltip({ active, payload, label }: {
  active?: boolean
  payload?: Array<{ value: number }>
  label?: string
}) {
  if (!active || !payload?.length || !label) {
    return null
  }
  const day = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric' }).format(new Date(`${label}T00:00:00`))
  return (
    <div className="rounded-xl border border-white/10 bg-ink-800 px-3 py-2 shadow-xl">
      <p className="text-[10px] text-muted">{day}</p>
      <p className="mono mt-1 text-sm font-medium text-lime">{payload[0].value.toLocaleString()} clicks</p>
    </div>
  )
}

export function LinkDetailsPage() {
  const { code = '' } = useParams()
  const [rangeDays, setRangeDays] = useState(30)
  const [copied, setCopied] = useState(false)
  const [copyError, setCopyError] = useState('')
  const range = dateRange(rangeDays)
  const linkQuery = useQuery({
    queryKey: ['link', code],
    queryFn: () => linksApi.get(code),
    enabled: Boolean(code),
  })
  const statsQuery = useQuery({
    queryKey: ['link-stats', code, range.from, range.to],
    queryFn: () => linksApi.stats(code, range.from, range.to),
    enabled: Boolean(code),
  })

  async function copyShortLink() {
    setCopied(false)
    setCopyError('')
    try {
      await navigator.clipboard.writeText(`${window.location.origin}/${code}`)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1800)
    } catch {
      setCopyError('Clipboard access is unavailable in this browser.')
    }
  }

  if (linkQuery.isPending) {
    return <div className="h-72 animate-pulse rounded-2xl border border-white/[0.07] bg-ink-900" aria-label="Loading link details" />
  }

  if (linkQuery.isError) {
    const notFound = linkQuery.error instanceof ApiError && linkQuery.error.status === 404
    return (
      <div className="mx-auto max-w-xl rounded-2xl border border-white/[0.08] bg-ink-900 px-6 py-14 text-center">
        <p className="mono text-[10px] uppercase tracking-[0.2em] text-coral">{notFound ? 'Link not found' : 'Unable to load'}</p>
        <h1 className="mt-3 text-2xl font-semibold tracking-[-0.05em] text-paper">{notFound ? 'This link is not in your ledger.' : 'The signal is quiet right now.'}</h1>
        <p role="alert" className="mt-2 text-sm text-muted">
          {linkQuery.error instanceof Error ? linkQuery.error.message : 'Please try again.'}
        </p>
        <Link to="/" className="mt-6 inline-flex items-center gap-2 rounded-xl bg-lime px-4 py-2.5 text-xs font-bold text-ink-950">
          <Icon name="arrow-left" size={14} /> Back to your links
        </Link>
      </div>
    )
  }

  const link = linkQuery.data
  const shortUrl = `${window.location.origin}/${link.code}`
  const daily = statsQuery.data?.daily ?? []

  return (
    <div className="animate-rise-in">
      <Link to="/" className="mb-7 inline-flex items-center gap-2 text-xs font-medium text-muted transition hover:text-lime">
        <Icon name="arrow-left" size={15} />
        All links
      </Link>

      <section className="relative overflow-hidden rounded-[24px] border border-white/[0.08] bg-ink-900 p-5 sm:p-7">
        <div className="surface-grid pointer-events-none absolute inset-0 opacity-30" />
        <div className="relative flex flex-col gap-6 lg:flex-row lg:items-start lg:justify-between">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-3">
              <p className="mono text-[10px] uppercase tracking-[0.2em] text-lime">Link / {link.code}</p>
              <LinkStatus enabled={link.enabled} expiresAt={link.expiresAt} />
            </div>
            <h1 className="mt-4 break-all text-3xl font-semibold tracking-[-0.06em] text-paper sm:text-4xl">{link.code}</h1>
            <a href={link.longUrl} target="_blank" rel="noreferrer" className="mt-3 flex max-w-3xl items-center gap-2 break-all text-sm leading-6 text-muted transition hover:text-paper">
              {link.longUrl}<Icon name="external" size={14} className="shrink-0" />
            </a>
            <div className="mt-5 flex flex-wrap items-center gap-x-5 gap-y-2 text-[11px] text-muted/70">
              <span className="inline-flex items-center gap-1.5"><Icon name="clock" size={13} /> Created {new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' }).format(new Date(link.createdAt))}</span>
              {link.expiresAt && (
                <span className="inline-flex items-center gap-1.5"><Icon name="clock" size={13} /> Expires {new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' }).format(new Date(link.expiresAt))}</span>
              )}
            </div>
          </div>
          <div className="flex shrink-0 flex-wrap gap-2">
            <button type="button" onClick={() => void copyShortLink()} className="inline-flex h-10 items-center gap-2 rounded-xl border border-white/[0.1] bg-ink-950/60 px-3 text-xs font-medium text-paper transition hover:border-lime/30">
              <Icon name={copied ? 'check' : 'copy'} size={14} className={copied ? 'text-lime' : 'text-muted'} />
              {copied ? 'Copied' : 'Copy link'}
            </button>
            <a href={shortUrl} target="_blank" rel="noreferrer" className="inline-flex h-10 items-center gap-2 rounded-xl bg-lime px-3 text-xs font-bold text-ink-950 transition hover:bg-[#d6ff82]">
              Open link <Icon name="arrow-up-right" size={14} />
            </a>
          </div>
        </div>
        {copyError && <p role="alert" className="relative mt-3 text-xs text-coral">{copyError}</p>}
      </section>

      <div className="mt-5 grid gap-3 sm:grid-cols-3">
        <div className="rounded-2xl border border-white/[0.07] bg-ink-900 p-5">
          <p className="text-[10px] font-medium uppercase tracking-[0.15em] text-muted">Total clicks</p>
          {statsQuery.isPending ? <div className="mt-3 h-9 w-20 animate-pulse rounded bg-white/[0.06]" /> : (
            <p className="mono mt-3 text-3xl font-medium tracking-[-0.06em] text-paper">{statsQuery.data?.totalClicks.toLocaleString() ?? '—'}</p>
          )}
          <p className="mt-2 text-[10px] text-muted/55">Analytics may take a few seconds to arrive</p>
        </div>
        <div className="rounded-2xl border border-white/[0.07] bg-ink-900 p-5">
          <p className="text-[10px] font-medium uppercase tracking-[0.15em] text-muted">Daily average</p>
          {statsQuery.isPending ? <div className="mt-3 h-9 w-20 animate-pulse rounded bg-white/[0.06]" /> : (
            <p className="mono mt-3 text-3xl font-medium tracking-[-0.06em] text-paper">
              {daily.length ? (daily.reduce((total, item) => total + item.clicks, 0) / rangeDays).toFixed(1) : '0.0'}
            </p>
          )}
          <p className="mt-2 text-[10px] text-muted/55">Across the selected date range</p>
        </div>
        <div className="rounded-2xl border border-white/[0.07] bg-ink-900 p-5">
          <p className="text-[10px] font-medium uppercase tracking-[0.15em] text-muted">Short link</p>
          <p className="mono mt-3 truncate text-base font-medium text-lime">{shortUrl.replace(/^https?:\/\//, '')}</p>
          <p className="mt-2 text-[10px] text-muted/55">Share it anywhere</p>
        </div>
      </div>

      <section className="mt-5 overflow-hidden rounded-2xl border border-white/[0.08] bg-ink-900">
        <div className="flex flex-col gap-3 border-b border-white/[0.07] px-5 py-5 sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <div>
            <p className="mono text-[10px] uppercase tracking-[0.18em] text-lime">Click activity</p>
            <h2 className="mt-1 text-lg font-semibold tracking-[-0.04em] text-paper">Every click leaves a trace.</h2>
          </div>
          <label className="relative">
            <span className="sr-only">Analytics date range</span>
            <select
              value={rangeDays}
              onChange={(event) => setRangeDays(Number(event.target.value))}
              className="h-9 appearance-none rounded-lg border border-white/[0.1] bg-ink-950 px-3 pr-9 text-xs text-paper outline-none focus:border-lime/50"
            >
              <option value={7}>Last 7 days</option>
              <option value={30}>Last 30 days</option>
              <option value={90}>Last 90 days</option>
            </select>
            <Icon name="chevron-down" size={13} className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-muted" />
          </label>
        </div>

        {statsQuery.isPending ? (
          <div className="m-5 h-[280px] animate-pulse rounded-xl bg-white/[0.035]" aria-label="Loading click chart" />
        ) : statsQuery.isError ? (
          <div className="px-5 py-16 text-center">
            <p role="alert" className="text-sm text-coral">
              {statsQuery.error instanceof Error ? statsQuery.error.message : 'Could not load analytics.'}
            </p>
            <button type="button" onClick={() => void statsQuery.refetch()} className="mt-4 text-xs font-semibold text-lime hover:text-lime/80">Try again</button>
          </div>
        ) : daily.every((item) => item.clicks === 0) ? (
          <div className="px-5 py-16 text-center">
            <div className="mx-auto grid h-12 w-12 place-items-center rounded-2xl bg-lime/[0.07] text-lime"><Icon name="trend" /></div>
            <h3 className="mt-4 text-sm font-semibold text-paper">The next click starts the story.</h3>
            <p className="mt-1 text-xs text-muted">Share your link and your activity will appear here.</p>
          </div>
        ) : (
          <div className="h-[280px] w-full px-1 pb-5 pt-4 sm:px-4">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={daily} margin={{ top: 8, right: 12, bottom: 0, left: -18 }}>
                <CartesianGrid stroke="rgba(255,255,255,.06)" vertical={false} />
                <XAxis
                  dataKey="day"
                  tickFormatter={(value: string) => new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric' }).format(new Date(`${value}T00:00:00`))}
                  tick={{ fill: '#858b7c', fontSize: 10 }}
                  tickLine={false}
                  axisLine={false}
                  minTickGap={30}
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: '#858b7c', fontSize: 10 }}
                  tickLine={false}
                  axisLine={false}
                  width={38}
                />
                <Tooltip content={<ChartTooltip />} cursor={{ stroke: 'rgba(201,243,106,.25)', strokeDasharray: '4 4' }} />
                <Line
                  type="monotone"
                  dataKey="clicks"
                  stroke="#c9f36a"
                  strokeWidth={2.5}
                  dot={false}
                  activeDot={{ r: 5, fill: '#c9f36a', stroke: '#161914', strokeWidth: 3 }}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        )}
      </section>

      <section className="mt-5 overflow-hidden rounded-2xl border border-white/[0.08] bg-ink-900">
        <div className="border-b border-white/[0.07] px-5 py-5 sm:px-6">
          <p className="mono text-[10px] uppercase tracking-[0.18em] text-lime">Traffic sources</p>
          <h2 className="mt-1 text-lg font-semibold tracking-[-0.04em] text-paper">Where visitors found you.</h2>
        </div>
        {statsQuery.isPending ? (
          <div className="space-y-3 p-5" aria-label="Loading referrers">
            <div className="h-10 animate-pulse rounded-lg bg-white/[0.04]" />
            <div className="h-10 animate-pulse rounded-lg bg-white/[0.04]" />
          </div>
        ) : statsQuery.isError ? (
          <p className="px-5 py-8 text-sm text-coral">Referrers could not be loaded.</p>
        ) : statsQuery.data?.referrers.length ? (
          <div className="divide-y divide-white/[0.055]">
            {statsQuery.data.referrers.map((referrer, index) => {
              const share = statsQuery.data!.totalClicks > 0
                ? Math.round((referrer.clicks / statsQuery.data!.totalClicks) * 100)
                : 0
              return (
                <div key={referrer.name} className="flex items-center gap-4 px-5 py-4 sm:px-6">
                  <span className="mono w-6 text-[10px] text-muted/50">0{index + 1}</span>
                  <span className="grid h-8 w-8 shrink-0 place-items-center rounded-lg border border-white/[0.07] bg-ink-950 text-muted"><Icon name="globe" size={15} /></span>
                  <span className="min-w-0 flex-1 truncate text-xs font-medium text-paper">{referrer.name || 'Direct / unknown'}</span>
                  <div className="hidden w-28 sm:block">
                    <div className="h-1 overflow-hidden rounded-full bg-white/[0.07]">
                      <div className="h-full rounded-full bg-lime/80" style={{ width: `${share}%` }} />
                    </div>
                  </div>
                  <span className="mono w-12 text-right text-xs text-paper/80">{referrer.clicks.toLocaleString()}</span>
                  <span className="mono w-10 text-right text-[10px] text-muted/60">{share}%</span>
                </div>
              )
            })}
          </div>
        ) : (
          <p className="px-5 py-8 text-center text-xs text-muted">No referrer data for this period yet.</p>
        )}
      </section>
    </div>
  )
}
