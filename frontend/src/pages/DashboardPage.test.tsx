import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { linksApi, type LinkPage } from '../lib/api'
import { DashboardPage } from './DashboardPage'

const page: LinkPage = {
  content: [
    {
      code: 'launch-1',
      longUrl: 'https://example.com/product/launch',
      enabled: true,
      expiresAt: null,
      clickCount: 18,
      createdAt: '2026-11-30T10:00:00Z',
    },
  ],
  page: 0,
  size: 10,
  totalElements: 1,
  totalPages: 1,
}

function renderDashboard() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('dashboard', () => {
  beforeEach(() => {
    vi.spyOn(linksApi, 'list').mockResolvedValue(page)
  })

  it('renders the link ledger and loaded link data', async () => {
    renderDashboard()

    expect(await screen.findByText('launch-1')).toBeInTheDocument()
    expect(screen.getByText('https://example.com/product/launch')).toBeInTheDocument()
    expect(within(screen.getByRole('row', { name: /launch-1/ })).getByText('18')).toBeInTheDocument()
  })

  it('shows a useful empty state for a new account', async () => {
    vi.mocked(linksApi.list).mockResolvedValue({
      ...page,
      content: [],
      totalElements: 0,
      totalPages: 0,
    })
    renderDashboard()

    expect(await screen.findByText('Your ledger starts here')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Create your first link' })).toBeInTheDocument()
  })

  it('opens the create dialog and validates URL protocol before submitting', async () => {
    const user = userEvent.setup()
    const createSpy = vi.spyOn(linksApi, 'create')
    renderDashboard()
    await screen.findByText('launch-1')

    await user.click(screen.getByRole('button', { name: 'Create link' }))
    await user.type(screen.getByLabelText(/Destination URL/), 'ftp://example.com/file')
    await user.click(screen.getByRole('button', { name: 'Create short link' }))

    expect(screen.getByRole('alert')).toHaveTextContent('Use an http or https URL.')
    expect(createSpy).not.toHaveBeenCalled()
  })

  it('debounces search and requests the matching page', async () => {
    const user = userEvent.setup()
    renderDashboard()

    await screen.findByText('launch-1')
    await user.type(screen.getByRole('textbox', { name: 'Search links' }), 'launch')
    await waitFor(() => {
      expect(linksApi.list).toHaveBeenLastCalledWith({
        page: 0,
        size: 10,
        sort: 'createdAt,desc',
        query: 'launch',
      })
    })
  })
})
