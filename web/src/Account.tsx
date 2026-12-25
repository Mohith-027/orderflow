import { useState, type FormEvent } from 'react'
import { ApiError, authenticate, type Session } from './api'

export function Account({ onSuccess }: { onSuccess: (session: Session) => void }) {
  const [register, setRegister] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const title = register ? 'Create account' : 'Sign in'

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    setBusy(true)
    setError('')
    try {
      const form = event.currentTarget
      const session = await authenticate(String(data.get('email')), String(data.get('password')), register)
      if (form.isConnected) onSuccess(session)
    } catch (e) {
      const status = e instanceof ApiError ? e.status : 0
      setError(status === 401 ? 'Check your email and password.'
        : status === 409 ? 'Email already registered. Try signing in.'
        : status === 400 ? 'Enter a valid email and a password of 12–128 characters.'
        : 'Could not reach your account. Try signing in again.')
    } finally {
      setBusy(false)
    }
  }

  return <form onSubmit={submit} className="grid gap-5 p-7">
    <h2 id="title">{title}</h2>
    <p>Local demo · Use synthetic details only.</p>
    <label>Email<input name="email" type="email" autoComplete="username" required maxLength={254} /></label>
    <label>Password<input type="password" name="password" minLength={12} maxLength={128}
      autoComplete={register ? 'new-password' : 'current-password'} required /></label>
    {register && <p>Use 12–128 characters.</p>}
    {error && <p role="alert">{error}</p>}
    <button className="primary" disabled={busy}>{busy ? 'Please wait…' : title}</button>
    <button type="button" disabled={busy} onClick={() => { setRegister(!register); setError('') }}>
      {register ? 'Already registered? Sign in' : 'Create account'}
    </button>
  </form>
}
