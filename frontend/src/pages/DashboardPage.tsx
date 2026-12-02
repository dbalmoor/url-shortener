import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Icon } from '../components/Icon'
import { ApiError, getShortLinkUrl, linksApi, type CreateLinkInput, type LinkItem } from '../lib/api'
import { useExpiryStatus } from '../lib/useExpiryStatus'

const pageSize = 10
const reservedAliases = new Set([
  'api',
  'login',
  'register',
  'refresh',
  'logout',
  'admin',
  'health',
  'actuator',
  'swagger-ui',
  'v3',
  'auth',
])

function StatusBadge({ link }: { link: LinkItem }) {
  const expired = useExpiryStatus(link.expiresAt)
  const tone = !link.enabled || expired
    ? 'border-coral/20 bg-coral/[0.08] text-coral'
    : 'border-lime/20 bg-lime/[0.07] text-lime'
  const label = !link.enabled ? 'Paused' : expired ? 'Expired' : 'Live'

  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wide ${tone}`}>
      <span className="h-1.5 w-1.5 rounded-full bg-current" />
      {label}
    </span>
  )
}

function LinkRow({
  link,
  onDelete,
  isDeleting,
}: {
  link: LinkItem
  onDelete(link: LinkItem): void
  isDeleting: boolean
}) {
  const shortUrl = getShortLinkUrl(link.code)
  return (
    <tr className="group border-b border-white/[0.055] transition hover:bg-white/[0.025]">
      <td className="py-4 pl-5 pr-3">
        <Link to={`/links/${encodeURIComponent(link.code)}`} className="inline-flex items-center gap-2 font-semibold text-paper transition hover:text-lime">
          <span className="mono text-[13px]">{link.code}</span>
          <Icon name="arrow-up-right" size={13} className="text-muted opacity-0 transition group-hover:opacity-100" />
        </Link>
        <a
          href={shortUrl}
          target="_blank"
          rel="noreferrer"
          className="mt-1 block max-w-[190px] truncate text-[11px] text-muted/65 hover:text-lime"
        >
          {shortUrl.replace(/^https?:\/\//, '')}
        </a>
      </td>
      <td className="max-w-[260px] px-3 py-4">
        <a
          href={link.longUrl}
          target="_blank"
          rel="noreferrer"
          className="flex items-center gap-2 text-xs text-muted transition hover:text-paper"
        >
          <span className="max-w-[230px] truncate">{link.longUrl}</span>
          <Icon name="external" size={12} className="shrink-0 opacity-50" />
        </a>
      </td>
      <td className="px-3 py-4"><StatusBadge link={link} /></td>
      <td className="mono px-3 py-4 text-right text-xs text-paper/80">{link.clickCount.toLocaleString()}</td>
      <td className="whitespace-nowrap px-5 py-4 text-right text-xs text-muted">
        {new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', year: 'numeric' }).format(new Date(link.createdAt))}
      </td>
      <td className="px-4 py-4 text-right">
        <button
          type="button"
          aria-label={`Delete ${link.code}`}
          disabled={isDeleting}
          onClick={() => onDelete(link)}
          className="rounded-lg border border-coral/20 px-3 py-1.5 text-[11px] font-medium text-coral transition hover:border-coral/40 hover:bg-coral/[0.08] disabled:opacity-50"
        >
          Delete
        </button>
      </td>
    </tr>
  )
}

function CreateLinkModal({ onClose }: { onClose(): void }) {
  const queryClient = useQueryClient()
  const [longUrl, setLongUrl] = useState('')
  const [alias, setAlias] = useState('')
  const [expiresAt, setExpiresAt] = useState('')
  const [validationError, setValidationError] = useState('')
  const [apiError, setApiError] = useState('')
  const createLink = useMutation({
    mutationFn: (input: CreateLinkInput) => linksApi.create(input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['links'] })
      onClose()
    },
    onError: (error) => {
      setApiError(error instanceof ApiError ? error.message : 'Could not create this link.')
    },
  })

  useEffect(() => {
    function closeOnEscape(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        onClose()
      }
    }
    window.addEventListener('keydown', closeOnEscape)
    return () => window.removeEventListener('keydown', closeOnEscape)
  }, [onClose])

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setValidationError('')
    setApiError('')
    const trimmedUrl = longUrl.trim()
    if (!trimmedUrl || trimmedUrl.length > 2048) {
      setValidationError('Enter a destination URL no longer than 2,048 characters.')
      return
    }
    try {
      const parsed = new URL(trimmedUrl)
      if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
        setValidationError('Use an http or https URL.')
        return
      }
    } catch {
      setValidationError('Enter a valid destination URL.')
      return
    }
    const trimmedAlias = alias.trim()
    if (
      trimmedAlias
      && (!/^[A-Za-z0-9_-]{3,30}$/.test(trimmedAlias) || reservedAliases.has(trimmedAlias.toLowerCase()))
    ) {
      setValidationError('Alias must be 3–30 letters, numbers, dashes, or underscores, and not a reserved word.')
      return
    }
    if (expiresAt && new Date(expiresAt).getTime() <= Date.now()) {
      setValidationError('Expiry must be a future date and time.')
      return
    }

    createLink.mutate({
      longUrl: trimmedUrl,
      ...(trimmedAlias ? { alias: trimmedAlias } : {}),
      ...(expiresAt ? { expiresAt: new Date(expiresAt).toISOString() } : {}),
    })
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 p-0 backdrop-blur-sm sm:items-center sm:p-5"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="create-link-title"
        className="animate-rise-in w-full max-w-[520px] rounded-t-[26px] border border-white/[0.1] bg-ink-900 p-6 shadow-[0_30px_100px_rgba(0,0,0,.7)] sm:rounded-[26px] sm:p-8"
      >
        <div className="mb-7 flex items-start justify-between">
          <div>
            <p className="mono text-[10px] uppercase tracking-[0.2em] text-lime">New destination</p>
            <h2 id="create-link-title" className="mt-2 text-2xl font-semibold tracking-[-0.06em] text-paper">Create a short link</h2>
            <p className="mt-1 text-sm text-muted">One clean URL. A clearer picture of what follows.</p>
          </div>
          <button type="button" aria-label="Close dialog" onClick={onClose} className="grid h-9 w-9 place-items-center rounded-full text-muted transition hover:bg-white/[0.07] hover:text-paper">
            <span aria-hidden="true" className="text-xl leading-none">×</span>
          </button>
        </div>

        <form className="space-y-5" onSubmit={handleSubmit} noValidate>
          <div>
            <label htmlFor="long-url" className="mb-2 block text-xs font-medium text-paper/80">Destination URL <span className="text-coral">*</span></label>
            <div className="flex items-center gap-3 rounded-xl border border-white/[0.1] bg-ink-950/70 px-4 transition focus-within:border-lime/60 focus-within:ring-4 focus-within:ring-lime/10">
              <Icon name="globe" size={17} className="shrink-0 text-muted/60" />
              <input
                autoFocus
                required
                id="long-url"
                type="url"
                maxLength={2048}
                value={longUrl}
                onChange={(event) => setLongUrl(event.target.value)}
                placeholder="https://your-site.com/story"
                className="h-12 min-w-0 flex-1 bg-transparent text-sm text-paper outline-none placeholder:text-muted/40"
              />
            </div>
            <p className="mt-2 text-[10px] text-muted/60">HTTP or HTTPS · up to 2,048 characters</p>
          </div>

          <div className="grid gap-5 sm:grid-cols-2">
            <div>
              <label htmlFor="alias" className="mb-2 block text-xs font-medium text-paper/80">Custom alias <span className="text-muted/50">optional</span></label>
              <div className="flex items-center rounded-xl border border-white/[0.1] bg-ink-950/70 px-3 focus-within:border-lime/60 focus-within:ring-4 focus-within:ring-lime/10">
                <span className="mono text-xs text-muted/55">/</span>
                <input
                  id="alias"
                  value={alias}
                  onChange={(event) => setAlias(event.target.value)}
                  maxLength={30}
                  placeholder="your-alias"
                  className="h-12 min-w-0 flex-1 bg-transparent px-2 text-sm text-paper outline-none placeholder:text-muted/40"
                />
              </div>
            </div>
            <div>
              <label htmlFor="expires-at" className="mb-2 block text-xs font-medium text-paper/80">Expiry <span className="text-muted/50">optional</span></label>
              <input
                id="expires-at"
                type="datetime-local"
                value={expiresAt}
                onChange={(event) => setExpiresAt(event.target.value)}
                className="h-12 w-full rounded-xl border border-white/[0.1] bg-ink-950/70 px-3 text-xs text-paper outline-none focus:border-lime/60 focus:ring-4 focus:ring-lime/10 [color-scheme:dark]"
              />
            </div>
          </div>

          {validationError && <p role="alert" className="text-xs leading-5 text-coral">{validationError}</p>}
          {apiError && <p role="alert" className="rounded-xl border border-coral/20 bg-coral/[0.08] px-4 py-3 text-xs text-coral">{apiError}</p>}

          <div className="flex flex-col-reverse gap-3 pt-2 sm:flex-row sm:justify-end">
            <button type="button" onClick={onClose} className="h-11 rounded-xl border border-white/[0.1] px-5 text-sm font-medium text-muted transition hover:border-white/20 hover:text-paper">
              Cancel
            </button>
            <button type="submit" disabled={createLink.isPending} className="flex h-11 items-center justify-center gap-2 rounded-xl bg-lime px-5 text-sm font-bold text-ink-950 transition hover:bg-[#d6ff82] disabled:opacity-60">
              {createLink.isPending ? 'Creating…' : 'Create short link'}
              {!createLink.isPending && <Icon name="arrow-up-right" size={15} />}
            </button>
          </div>
        </form>
      </section>
    </div>
  )
}

function LoadingRows() {
  return (
    <div className="space-y-3 p-5" aria-label="Loading links">
      {Array.from({ length: 5 }, (_, index) => (
        <div key={index} className="h-14 animate-pulse rounded-xl bg-white/[0.04]" />
      ))}
    </div>
  )
}

export function DashboardPage() {
  const queryClient = useQueryClient()
  const [query, setQuery] = useState('')
  const [debouncedQuery, setDebouncedQuery] = useState('')
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState('createdAt,desc')
  const [isCreateOpen, setIsCreateOpen] = useState(false)
  const [linkToDelete, setLinkToDelete] = useState<LinkItem | null>(null)
  const [deleteError, setDeleteError] = useState('')

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedQuery(query.trim())
      setPage(0)
    }, 250)
    return () => window.clearTimeout(timer)
  }, [query])

  const linksQuery = useQuery({
    queryKey: ['links', { page, size: pageSize, sort, query: debouncedQuery }],
    queryFn: () => linksApi.list({ page, size: pageSize, sort, query: debouncedQuery }),
    placeholderData: (previous) => previous,
  })
  const deleteLink = useMutation({
    mutationFn: (code: string) => linksApi.delete(code),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['links'] })
      setLinkToDelete(null)
    },
    onError: (error) => {
      setDeleteError(error instanceof ApiError ? error.message : 'Could not delete this link.')
    },
  })
  const links = linksQuery.data?.content ?? []
  const pageClicks = links.reduce((total, link) => total + link.clickCount, 0)

  function openCreate() {
    setIsCreateOpen(true)
  }

  function openDelete(link: LinkItem) {
    deleteLink.reset()
    setDeleteError('')
    setLinkToDelete(link)
  }

  function closeDelete() {
    if (!deleteLink.isPending) {
      setLinkToDelete(null)
      setDeleteError('')
      deleteLink.reset()
    }
  }

  return (
    <div className="animate-rise-in">
      <div className="mb-8 flex flex-col gap-5 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="mono text-[10px] uppercase tracking-[0.2em] text-lime">Your workspace / 01</p>
          <h1 className="mt-3 text-4xl font-semibold tracking-[-0.07em] text-paper sm:text-[48px]">The link ledger<span className="text-lime">.</span></h1>
          <p className="mt-2 max-w-lg text-sm leading-6 text-muted">A small collection of links with a lot to say about where they go.</p>
        </div>
        <button type="button" onClick={openCreate} className="group inline-flex h-11 shrink-0 items-center justify-center gap-2 rounded-xl bg-lime px-4 text-sm font-bold text-ink-950 transition hover:bg-[#d6ff82]">
          <Icon name="plus" size={17} />
          Create link
        </button>
      </div>

      <section className="mb-6 grid gap-3 sm:grid-cols-3">
        <div className="relative overflow-hidden rounded-2xl border border-white/[0.07] bg-ink-900 p-5">
          <span className="absolute -right-4 -top-8 h-24 w-24 rounded-full bg-lime/[0.08] blur-2xl" />
          <p className="relative text-[11px] font-medium uppercase tracking-[0.12em] text-muted">Links in this view</p>
          <p className="relative mt-3 text-3xl font-semibold tracking-[-0.06em] text-paper">{linksQuery.data?.totalElements ?? '—'}</p>
          <span className="relative mt-2 inline-flex items-center gap-1.5 text-[10px] text-muted/65"><Icon name="link" size={12} /> Your owned short links</span>
        </div>
        <div className="rounded-2xl border border-white/[0.07] bg-ink-900 p-5">
          <p className="text-[11px] font-medium uppercase tracking-[0.12em] text-muted">Clicks in this page</p>
          <p className="mt-3 text-3xl font-semibold tracking-[-0.06em] text-paper">{pageClicks.toLocaleString()}</p>
          <span className="mt-2 inline-flex items-center gap-1.5 text-[10px] text-muted/65"><Icon name="trend" size={12} /> Open a link for the full picture</span>
        </div>
        <div className="rounded-2xl border border-white/[0.07] bg-ink-900 p-5">
          <p className="text-[11px] font-medium uppercase tracking-[0.12em] text-muted">Workspace pulse</p>
          <p className="mt-3 flex items-center gap-2 text-3xl font-semibold tracking-[-0.06em] text-paper">
            <span className="h-2 w-2 rounded-full bg-lime shadow-[0_0_12px_#c9f36a]" />
            Live
          </p>
          <span className="mt-2 inline-flex items-center gap-1.5 text-[10px] text-muted/65"><Icon name="spark" size={12} /> Redirects are ready</span>
        </div>
      </section>

      <section className="overflow-hidden rounded-2xl border border-white/[0.08] bg-ink-900 shadow-[0_24px_70px_-45px_rgba(0,0,0,.8)]">
        <div className="flex flex-col gap-4 border-b border-white/[0.07] p-4 sm:flex-row sm:items-center sm:justify-between sm:px-5">
          <div>
            <h2 className="text-sm font-semibold text-paper">Your links</h2>
            <p className="mt-1 text-[11px] text-muted/65">Search, sort, and follow the signal.</p>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <label className="relative block sm:w-[245px]">
              <span className="sr-only">Search links</span>
              <Icon name="search" size={15} className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-muted/60" />
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="Search code or destination"
                className="h-10 w-full rounded-lg border border-white/[0.08] bg-ink-950/75 pl-9 pr-3 text-xs text-paper outline-none placeholder:text-muted/45 focus:border-lime/50"
              />
            </label>
            <label className="relative">
              <span className="sr-only">Sort links</span>
              <select
                value={sort}
                onChange={(event) => {
                  setSort(event.target.value)
                  setPage(0)
                }}
                className="h-10 w-full appearance-none rounded-lg border border-white/[0.08] bg-ink-950/75 py-0 pl-3 pr-9 text-xs text-paper outline-none focus:border-lime/50 sm:w-[160px]"
              >
                <option value="createdAt,desc">Newest first</option>
                <option value="createdAt,asc">Oldest first</option>
                <option value="clickCount,desc">Most clicked</option>
                <option value="clickCount,asc">Least clicked</option>
              </select>
              <Icon name="chevron-down" size={13} className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-muted" />
            </label>
          </div>
        </div>

        {linksQuery.isPending ? (
          <LoadingRows />
        ) : linksQuery.isError ? (
          <div className="px-6 py-14 text-center">
            <p role="alert" className="text-sm text-coral">
              {linksQuery.error instanceof ApiError ? linksQuery.error.message : 'Could not load your links.'}
            </p>
            <button type="button" onClick={() => void linksQuery.refetch()} className="mt-4 rounded-lg border border-white/10 px-4 py-2 text-xs font-medium text-paper hover:border-lime/40">
              Try again
            </button>
          </div>
        ) : links.length === 0 ? (
          <div className="px-6 py-16 text-center">
            <div className="mx-auto grid h-14 w-14 place-items-center rounded-2xl border border-lime/15 bg-lime/[0.06] text-lime">
              <Icon name={debouncedQuery ? 'search' : 'link'} size={22} />
            </div>
            <h3 className="mt-5 text-lg font-semibold tracking-tight text-paper">
              {debouncedQuery ? 'No matching links' : 'Your ledger starts here'}
            </h3>
            <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-muted">
              {debouncedQuery ? 'Try another code or URL fragment.' : 'Create your first short link and see what happens after the click.'}
            </p>
            {!debouncedQuery && <button type="button" onClick={openCreate} className="mt-5 rounded-xl bg-lime px-4 py-2.5 text-xs font-bold text-ink-950 transition hover:bg-[#d6ff82]">Create your first link</button>}
          </div>
        ) : (
          <>
            <div className="scrollbar-hidden overflow-x-auto">
              <table className="w-full min-w-[760px] border-collapse text-left">
                <thead>
                  <tr className="border-b border-white/[0.06] text-[10px] font-medium uppercase tracking-[0.13em] text-muted/60">
                    <th scope="col" className="py-3 pl-5 pr-3">Short link</th>
                    <th scope="col" className="px-3 py-3">Destination</th>
                    <th scope="col" className="px-3 py-3">Status</th>
                    <th scope="col" className="px-3 py-3 text-right">Clicks</th>
                    <th scope="col" className="px-5 py-3 text-right">Created</th>
                    <th scope="col" className="px-4 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {links.map((link) => (
                    <LinkRow
                      key={link.code}
                      link={link}
                      onDelete={openDelete}
                      isDeleting={deleteLink.isPending && deleteLink.variables === link.code}
                    />
                  ))}
                </tbody>
              </table>
            </div>
            <div className="flex flex-col gap-3 border-t border-white/[0.07] px-5 py-4 text-xs text-muted sm:flex-row sm:items-center sm:justify-between">
              <span>
                Showing <span className="text-paper">{linksQuery.data!.totalElements === 0 ? 0 : page * pageSize + 1}–{Math.min((page + 1) * pageSize, linksQuery.data!.totalElements)}</span>
                {' '}of <span className="text-paper">{linksQuery.data!.totalElements}</span> links
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setPage((current) => Math.max(0, current - 1))}
                  disabled={page === 0 || linksQuery.isFetching}
                  aria-label="Previous page"
                  className="grid h-8 w-8 place-items-center rounded-lg border border-white/[0.08] text-muted transition hover:border-lime/30 hover:text-paper disabled:opacity-30"
                >
                  <Icon name="chevron-left" size={15} />
                </button>
                <span className="min-w-[72px] text-center text-[11px]">
                  Page {linksQuery.data!.totalPages === 0 ? 0 : page + 1} / {linksQuery.data!.totalPages}
                </span>
                <button
                  type="button"
                  onClick={() => setPage((current) => current + 1)}
                  disabled={page + 1 >= linksQuery.data!.totalPages || linksQuery.isFetching}
                  aria-label="Next page"
                  className="grid h-8 w-8 place-items-center rounded-lg border border-white/[0.08] text-muted transition hover:border-lime/30 hover:text-paper disabled:opacity-30"
                >
                  <Icon name="chevron-right" size={15} />
                </button>
              </div>
            </div>
          </>
        )}
      </section>
      {isCreateOpen && <CreateLinkModal onClose={() => setIsCreateOpen(false)} />}
      {linkToDelete && (
        <div
          className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 p-0 backdrop-blur-sm sm:items-center sm:p-5"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) closeDelete()
          }}
        >
          <section
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="delete-link-title"
            aria-describedby="delete-link-description"
            className="animate-rise-in w-full max-w-[440px] rounded-t-[26px] border border-white/[0.1] bg-ink-900 p-6 shadow-[0_30px_100px_rgba(0,0,0,.7)] sm:rounded-[26px] sm:p-8"
          >
            <p className="mono text-[10px] uppercase tracking-[0.2em] text-coral">Confirm deletion</p>
            <h2 id="delete-link-title" className="mt-3 text-2xl font-semibold tracking-[-0.06em] text-paper">
              Delete /{linkToDelete.code}?
            </h2>
            <p id="delete-link-description" className="mt-3 text-sm leading-6 text-muted">
              This link will be removed from your dashboard and stop redirecting. Its code stays reserved.
            </p>
            {deleteError && (
              <p role="alert" className="mt-4 rounded-xl border border-coral/20 bg-coral/[0.08] px-4 py-3 text-sm text-coral">
                {deleteError}
              </p>
            )}
            <div className="mt-7 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
              <button
                type="button"
                onClick={closeDelete}
                disabled={deleteLink.isPending}
                className="h-11 rounded-xl border border-white/[0.1] px-5 text-sm font-medium text-muted transition hover:border-white/20 hover:text-paper disabled:opacity-50"
              >
                Cancel deletion
              </button>
              <button
                type="button"
                onClick={() => deleteLink.mutate(linkToDelete.code)}
                disabled={deleteLink.isPending}
                className="h-11 rounded-xl bg-coral px-5 text-sm font-bold text-ink-950 transition hover:bg-coral/80 disabled:opacity-50"
              >
                {deleteLink.isPending ? 'Deleting…' : 'Confirm delete'}
              </button>
            </div>
          </section>
        </div>
      )}
    </div>
  )
}
