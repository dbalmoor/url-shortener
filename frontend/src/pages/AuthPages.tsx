import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { Icon } from '../components/Icon'
import { ApiError, authApi } from '../lib/api'

function AuthFrame({
  eyebrow,
  title,
  description,
  children,
  footer,
}: {
  eyebrow: string
  title: string
  description: string
  children: ReactNode
  footer: ReactNode
}) {
  return (
    <div className="relative min-h-screen overflow-hidden bg-ink-950 px-5 py-5 sm:px-8 sm:py-8">
      <div className="surface-grid pointer-events-none absolute inset-0 opacity-60" />
      <Link to="/" className="relative z-10 inline-flex items-center gap-3">
        <span className="grid h-9 w-9 place-items-center rounded-xl bg-lime text-ink-950">
          <Icon name="link" size={19} />
        </span>
        <span className="text-[19px] font-bold tracking-[-0.06em] text-paper">
          linkly<span className="text-lime">.</span>
        </span>
      </Link>

      <main className="relative mx-auto grid min-h-[calc(100vh-90px)] max-w-6xl items-center gap-12 py-10 lg:grid-cols-[1.05fr_0.95fr] lg:gap-20">
        <section className="hidden max-w-xl lg:block">
          <div className="mb-7 inline-flex items-center gap-2 rounded-full border border-lime/20 bg-lime/[0.06] px-3 py-1.5 text-[11px] font-medium uppercase tracking-[0.16em] text-lime">
            <Icon name="spark" size={14} />
            {eyebrow}
          </div>
          <h1 className="max-w-[570px] text-5xl font-semibold leading-[1.02] tracking-[-0.07em] text-paper xl:text-[68px]">
            Make every
            <br />
            click <span className="font-serif font-normal italic text-lime">count.</span>
          </h1>
          <p className="mt-6 max-w-md text-base leading-7 text-muted">
            Short links with a long view. Create, share, and understand what happens after the click.
          </p>

          <div className="relative mt-12 overflow-hidden rounded-[26px] border border-white/[0.08] bg-ink-900 p-6 shadow-2xl">
            <div className="absolute -right-10 -top-20 h-52 w-52 rounded-full bg-lime/[0.07] blur-3xl" />
            <div className="relative flex items-center justify-between">
              <span className="text-xs font-medium text-muted">LIVE SIGNAL / 24H</span>
              <span className="flex items-center gap-2 rounded-full bg-lime/10 px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wide text-lime">
                <span className="h-1.5 w-1.5 rounded-full bg-lime" />
                Connected
              </span>
            </div>
            <div className="relative mt-6 flex items-end justify-between">
              <div>
                <p className="mono text-[11px] text-muted">click-through activity</p>
                <p className="mt-2 text-4xl font-semibold tracking-[-0.07em] text-paper">1,284</p>
              </div>
              <span className="mb-1 inline-flex items-center gap-1 text-xs font-medium text-lime">
                <Icon name="trend" size={14} />
                18.6%
              </span>
            </div>
            <div className="relative mt-6 flex h-16 items-end gap-1.5" aria-hidden="true">
              {[28, 42, 34, 55, 39, 68, 46, 60, 42, 79, 58, 68, 51, 91, 62, 73, 56, 83, 64, 100].map(
                (height, index) => (
                  <span
                    key={index}
                    className="flex-1 rounded-t-sm bg-lime/70 transition-colors hover:bg-lime"
                    style={{ height: `${height}%`, opacity: 0.3 + index * 0.035 }}
                  />
                ),
              )}
            </div>
            <div className="relative mt-4 flex justify-between text-[10px] text-muted/70">
              <span>00:00</span>
              <span>06:00</span>
              <span>12:00</span>
              <span>18:00</span>
              <span>NOW</span>
            </div>
          </div>
          <p className="mt-6 text-[11px] uppercase tracking-[0.16em] text-muted/50">
            Thoughtful links. Useful signals.
          </p>
        </section>

        <section className="animate-rise-in mx-auto w-full max-w-[440px]">
          <div className="rounded-[26px] border border-white/[0.09] bg-ink-900/90 p-6 shadow-[0_30px_90px_-40px_rgba(0,0,0,.8)] sm:p-9">
            <div className="mb-8">
              <p className="mono text-[10px] uppercase tracking-[0.2em] text-lime">{eyebrow}</p>
              <h2 className="mt-3 text-3xl font-semibold tracking-[-0.06em] text-paper">{title}</h2>
              <p className="mt-2 text-sm leading-6 text-muted">{description}</p>
            </div>
            {children}
          </div>
          <div className="mt-5 text-center text-xs text-muted/70">{footer}</div>
        </section>
      </main>
    </div>
  )
}

function Field({
  id,
  label,
  type = 'text',
  value,
  onChange,
  placeholder,
  autoComplete,
  error,
}: {
  id: string
  label: string
  type?: string
  value: string
  onChange(value: string): void
  placeholder: string
  autoComplete?: string
  error?: string
}) {
  return (
    <div>
      <label htmlFor={id} className="mb-2 block text-xs font-medium text-paper/80">
        {label}
      </label>
      <input
        id={id}
        name={id}
        type={type}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
        autoComplete={autoComplete}
        aria-invalid={Boolean(error)}
        aria-describedby={error ? `${id}-error` : undefined}
        className="h-12 w-full rounded-xl border border-white/[0.1] bg-ink-950/70 px-4 text-sm text-paper outline-none transition placeholder:text-muted/45 hover:border-white/20 focus:border-lime/60 focus:ring-4 focus:ring-lime/10"
      />
      {error && (
        <p id={`${id}-error`} className="mt-1.5 text-xs text-coral">
          {error}
        </p>
      )}
    </div>
  )
}

function validateCredentials(email: string, password: string, includePasswordMinimum: boolean) {
  const errors: { email?: string; password?: string } = {}
  if (!email.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) {
    errors.email = 'Enter a valid email address.'
  }
  if (!password) {
    errors.password = 'Enter your password.'
  } else if (includePasswordMinimum && password.length < 8) {
    errors.password = 'Use at least 8 characters.'
  }
  return errors
}

export function LoginPage() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const destination = (location.state as { from?: { pathname?: string } } | null)?.from?.pathname ?? '/'
  const locationState = location.state as { email?: string; notice?: string } | null
  const suggestedEmail = locationState?.email ?? ''
  const notice = locationState?.notice
  const [email, setEmail] = useState(suggestedEmail)
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [fieldErrors, setFieldErrors] = useState<{ email?: string; password?: string }>({})
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError('')
    const validation = validateCredentials(email, password, false)
    if (Object.keys(validation).length > 0) {
      setFieldErrors(validation)
      return
    }

    setFieldErrors({})
    setIsSubmitting(true)
    try {
      await signIn(email.trim(), password)
      navigate(destination, { replace: true })
    } catch (reason) {
      setError(reason instanceof ApiError ? reason.message : 'Something went wrong. Please try again.')
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <AuthFrame
      eyebrow="Welcome back"
      title="Sign in."
      description="Your links and their signals are right where you left them."
      footer={<>New to Linkly? <Link to="/register" className="font-semibold text-lime hover:text-lime/80">Create an account</Link></>}
    >
      <form className="space-y-5" onSubmit={(event) => void handleSubmit(event)} noValidate>
        {notice && <p role="status" className="rounded-xl border border-lime/20 bg-lime/[0.07] px-4 py-3 text-xs text-lime">{notice}</p>}
        <Field
          id="email"
          label="Email address"
          type="email"
          value={email}
          onChange={(value) => {
            setEmail(value)
            setFieldErrors((current) => ({ ...current, email: undefined }))
          }}
          placeholder="you@company.com"
          autoComplete="email"
          error={fieldErrors.email}
        />
        <Field
          id="password"
          label="Password"
          type="password"
          value={password}
          onChange={(value) => {
            setPassword(value)
            setFieldErrors((current) => ({ ...current, password: undefined }))
          }}
          placeholder="Your password"
          autoComplete="current-password"
          error={fieldErrors.password}
        />
        {error && (
          <p role="alert" className="rounded-xl border border-coral/20 bg-coral/[0.08] px-4 py-3 text-sm text-coral">
            {error}
          </p>
        )}
        <button
          type="submit"
          disabled={isSubmitting}
          className="group flex h-12 w-full items-center justify-center gap-2 rounded-xl bg-lime px-5 text-sm font-bold text-ink-950 transition hover:bg-[#d6ff82] disabled:opacity-60"
        >
          {isSubmitting ? 'Signing in…' : 'Sign in'}
          {!isSubmitting && <Icon name="arrow-up-right" size={16} className="transition group-hover:translate-x-0.5 group-hover:-translate-y-0.5" />}
        </button>
      </form>
      <p className="mt-6 text-center text-[11px] leading-5 text-muted/60">
        Secure access, with your session kept in memory on this device.
      </p>
    </AuthFrame>
  )
}

export function RegisterPage() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [fieldErrors, setFieldErrors] = useState<{ email?: string; password?: string }>({})
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError('')
    const validation = validateCredentials(email, password, true)
    if (Object.keys(validation).length > 0) {
      setFieldErrors(validation)
      return
    }

    setFieldErrors({})
    setIsSubmitting(true)
    try {
      await authApi.register(email.trim(), password)
      navigate('/login', {
        replace: true,
        state: { email: email.trim(), notice: 'Account created. Sign in to start sharing.' },
      })
    } catch (reason) {
      setError(reason instanceof ApiError ? reason.message : 'Something went wrong. Please try again.')
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <AuthFrame
      eyebrow="A better link starts here"
      title="Create account."
      description="Set up your space and make your first link in less than a minute."
      footer={<>Already have an account? <Link to="/login" className="font-semibold text-lime hover:text-lime/80">Sign in</Link></>}
    >
      <form className="space-y-5" onSubmit={(event) => void handleSubmit(event)} noValidate>
        <Field
          id="email"
          label="Email address"
          type="email"
          value={email}
          onChange={(value) => {
            setEmail(value)
            setFieldErrors((current) => ({ ...current, email: undefined }))
          }}
          placeholder="you@company.com"
          autoComplete="email"
          error={fieldErrors.email}
        />
        <Field
          id="password"
          label="Create a password"
          type="password"
          value={password}
          onChange={(value) => {
            setPassword(value)
            setFieldErrors((current) => ({ ...current, password: undefined }))
          }}
          placeholder="At least 8 characters"
          autoComplete="new-password"
          error={fieldErrors.password}
        />
        {error && (
          <p role="alert" className="rounded-xl border border-coral/20 bg-coral/[0.08] px-4 py-3 text-sm text-coral">
            {error}
          </p>
        )}
        <button
          type="submit"
          disabled={isSubmitting}
          className="group flex h-12 w-full items-center justify-center gap-2 rounded-xl bg-lime px-5 text-sm font-bold text-ink-950 transition hover:bg-[#d6ff82] disabled:opacity-60"
        >
          {isSubmitting ? 'Creating account…' : 'Create account'}
          {!isSubmitting && <Icon name="arrow-up-right" size={16} className="transition group-hover:translate-x-0.5 group-hover:-translate-y-0.5" />}
        </button>
      </form>
      <p className="mt-6 text-center text-[11px] leading-5 text-muted/60">
        By continuing, you agree to use Linkly responsibly.
      </p>
    </AuthFrame>
  )
}
