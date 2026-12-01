import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { linksApi, type LinkStats } from '../lib/api'
import { LinkDetailsPage } from './LinkDetailsPage'

const link = {
  code: 'story-1',
  longUrl: 'https://example.com/story',
  enabled: true,
  expiresAt: null,
  clickCount: 9,
  createdAt: '2026-11-30T10:00:00Z',
}

function renderDetails() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/links/story-1']}>
        <Routes>
          <Route path="/links/:code" element={<LinkDetailsPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('link details', () => {
  beforeEach(() => {
    vi.spyOn(linksApi, 'get').mockResolvedValue(link)
  })

  it('shows click activity and referrers from the typed stats response', async () => {
    const stats: LinkStats = {
      from: '2026-11-01',
      to: '2026-11-30',
      totalClicks: 12,
      daily: [{ day: '2026-11-30', clicks: 12 }],
      referrers: [{ name: 'news.example', clicks: 8 }],
      browsers: [{ name: 'Firefox', clicks: 7 }],
      devices: [{ name: 'Desktop', clicks: 7 }],
    }
    vi.spyOn(linksApi, 'stats').mockResolvedValue(stats)
    renderDetails()

    expect(await screen.findByText('story-1')).toBeInTheDocument()
    expect(await screen.findByText('Every click leaves a trace.')).toBeInTheDocument()
    expect(screen.getByText('news.example')).toBeInTheDocument()
    expect(screen.getByText('12')).toBeInTheDocument()
  })

  it('shows an honest empty state when analytics have no clicks', async () => {
    vi.spyOn(linksApi, 'stats').mockResolvedValue({
      from: '2026-11-01',
      to: '2026-11-30',
      totalClicks: 0,
      daily: [{ day: '2026-11-30', clicks: 0 }],
      referrers: [],
      browsers: [],
      devices: [],
    })
    renderDetails()

    expect(await screen.findByText('The next click starts the story.')).toBeInTheDocument()
    expect(screen.getByText('No referrer data for this period yet.')).toBeInTheDocument()
  })
})
