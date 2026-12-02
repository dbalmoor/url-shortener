import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, linksApi, type LinkPage } from '../lib/api'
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
    const row = within(screen.getByRole('row', { name: /launch-1/ }))
    expect(row.getByText('18')).toBeInTheDocument()
    expect(row.getByRole('link', { name: 'localhost:8080/launch-1' })).toHaveAttribute(
      'href',
      'http://localhost:8080/launch-1',
    )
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

  it('cancels link deletion without calling the API', async () => {
    const user = userEvent.setup()
    const deleteSpy = vi.spyOn(linksApi, 'delete').mockResolvedValue(undefined)
    renderDashboard()

    await screen.findByText('launch-1')
    await user.click(screen.getByRole('button', { name: 'Delete launch-1' }))
    expect(screen.getByRole('alertdialog')).toHaveTextContent('Its code stays reserved.')

    await user.click(screen.getByRole('button', { name: 'Cancel deletion' }))

    expect(deleteSpy).not.toHaveBeenCalled()
    expect(screen.getByText('launch-1')).toBeInTheDocument()
  })

  it('deletes a confirmed link and refreshes the link list', async () => {
    const user = userEvent.setup()
    const emptyPage: LinkPage = { ...page, content: [], totalElements: 0, totalPages: 0 }
    vi.mocked(linksApi.list)
      .mockResolvedValueOnce(page)
      .mockResolvedValueOnce(emptyPage)
    const deleteSpy = vi.spyOn(linksApi, 'delete').mockResolvedValue(undefined)
    renderDashboard()

    await screen.findByText('launch-1')
    await user.click(screen.getByRole('button', { name: 'Delete launch-1' }))
    await user.click(screen.getByRole('button', { name: 'Confirm delete' }))

    await waitFor(() => expect(deleteSpy).toHaveBeenCalledWith('launch-1'))
    expect(await screen.findByText('Your ledger starts here')).toBeInTheDocument()
  })

  it('keeps the link and shows the API error when deletion fails', async () => {
    const user = userEvent.setup()
    vi.spyOn(linksApi, 'delete').mockRejectedValue(new ApiError('Link could not be deleted', 500))
    renderDashboard()

    await screen.findByText('launch-1')
    await user.click(screen.getByRole('button', { name: 'Delete launch-1' }))
    await user.click(screen.getByRole('button', { name: 'Confirm delete' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Link could not be deleted')
    expect(screen.getByText('launch-1')).toBeInTheDocument()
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
