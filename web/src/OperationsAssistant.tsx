import { useEffect, useRef, useState, type FormEvent } from 'react'
import { request } from './api'

type Summary = {
  focus: 'SALES' | 'INVENTORY'
  salesSummary: string
  inventorySummary: string
  evidence: {
    from: string
    asOf: string
    lowStockItems: { sku: string, available: number }[]
  }
}

export function OperationsAssistant({ token }: { token: string }) {
  const [days, setDays] = useState(7)
  const [result, setResult] = useState<Summary>()
  const [status, setStatus] = useState<'idle' | 'pending' | 'failed'>('idle')
  const active = useRef<AbortController>(null)
  useEffect(() => () => active.current?.abort(), [])

  async function load(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (status === 'pending') return
    const controller = new AbortController()
    active.current = controller
    setStatus('pending')
    setResult(undefined)
    try {
      const summary = await request<Summary>('admin/assistant/operations?days=' + days, {
        method: 'POST', headers: { Authorization: 'Bearer ' + token }, signal: controller.signal,
      })
      if (!controller.signal.aborted) {
        setResult(summary)
        setStatus('idle')
      }
    } catch {
      if (!controller.signal.aborted) setStatus('failed')
    }
  }

  return <section className="grid gap-3">
    <form className="flex flex-wrap items-end gap-2" onSubmit={load}>
      <label>Sales window
        <select className="ml-2" value={days} disabled={status === 'pending'}
          onChange={event => setDays(Number(event.target.value))}>
          <option value="7">Last 7 days</option>
          <option value="30">Last 30 days</option>
          <option value="90">Last 90 days</option>
        </select>
      </label>
      <button className="primary" disabled={status === 'pending'}>Summarise operations</button>
    </form>
    {status === 'pending' && <p role="status">Preparing sales and inventory summary…</p>}
    {status === 'failed' && <p role="alert">The assistant is unavailable. Orders and inventory remain accessible.</p>}
    {result && <div className="grid gap-3" aria-live="polite">
      <p>{new Date(result.evidence.from).toLocaleDateString()} through {new Date(result.evidence.asOf).toLocaleDateString()}</p>
      {result.focus === 'INVENTORY'
        ? <><p>{result.inventorySummary}</p><p>{result.salesSummary}</p></>
        : <><p>{result.salesSummary}</p><p>{result.inventorySummary}</p></>}
      {!!result.evidence.lowStockItems.length && <ul>
        {result.evidence.lowStockItems.map(row => <li key={row.sku}>{row.sku} · {row.available} available</li>)}
      </ul>}
    </div>}
  </section>
}
