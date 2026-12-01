import { Link } from 'react-router-dom'
import { Icon } from '../components/Icon'

export function NotFoundPage() {
  return (
    <main className="relative grid min-h-screen place-items-center overflow-hidden px-5 py-16">
      <div className="surface-grid pointer-events-none absolute inset-0 opacity-40" />
      <section className="relative max-w-lg text-center">
        <p className="mono text-[11px] uppercase tracking-[0.22em] text-lime">Signal lost / 404</p>
        <p className="mt-5 text-[clamp(7rem,24vw,13rem)] font-semibold leading-[0.8] tracking-[-0.12em] text-paper/[0.08]">404</p>
        <h1 className="mt-7 text-3xl font-semibold tracking-[-0.06em] text-paper">This page took a wrong turn.</h1>
        <p className="mt-3 text-sm leading-6 text-muted">The link may have moved, or it may never have existed.</p>
        <Link to="/" className="mt-7 inline-flex items-center gap-2 rounded-xl bg-lime px-4 py-2.5 text-xs font-bold text-ink-950 transition hover:bg-[#d6ff82]">
          <Icon name="arrow-left" size={15} /> Back to Linkly
        </Link>
      </section>
    </main>
  )
}
