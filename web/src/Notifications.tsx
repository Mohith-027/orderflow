import { useEffect, useState } from 'react'
import { ApiError, request } from './api'
import { auth, titleCase } from './Checkout'

type Notice = { eventId: number, orderId: string, eventType: string, occurredAt: string, deliveredAt: string }

export function Notifications({ token, openOrder }: { token: string, openOrder: (id: string) => void }) {
  const [notices, setNotices] = useState<Notice[]>()
  const [error, setError] = useState('')
  const [page, setPage] = useState(0)
  const [retry, setRetry] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    setNotices(undefined); setError('')
    request<Notice[]>('me/notifications?page=' + page + '&size=20', { ...auth(token), signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setNotices(data) })
      .catch(e => {
        if (!controller.signal.aborted) setError(e instanceof ApiError && e.status === 401
          ? 'Session expired. Sign in again.' : 'Notifications unavailable.')
      })
    return () => controller.abort()
  }, [token, page, retry])
  return <div className="grid gap-4 p-7">
    <h2 id="title">Order notifications</h2>
    <p>Local order updates arrive asynchronously when enabled in your profile.</p>
    <button className="outline-btn" onClick={() => setRetry(n => n + 1)}>Refresh notifications</button>
    {error && <p role="alert">{error}</p>}
    {!notices ? !error && <p role="status">Loading notifications…</p> : <>
      {!notices.length && <p role="status">No notifications on this page.</p>}
      <ul className="grid gap-2">{notices.map(notice => <li key={notice.eventId}>
        <button className="outline-btn text-left w-full" onClick={() => openOrder(notice.orderId)}>
          <span className="block capitalize">{titleCase(notice.eventType)}</span>
          <small>{new Date(notice.occurredAt).toLocaleString()}</small>
        </button>
      </li>)}</ul>
      <nav className="flex justify-between">
        <button disabled={page === 0} onClick={() => setPage(n => n - 1)}>Previous</button>
        <span>Page {page + 1}</span>
        <button disabled={notices.length < 20} onClick={() => setPage(n => n + 1)}>Next</button>
      </nav>
    </>}
  </div>
}
