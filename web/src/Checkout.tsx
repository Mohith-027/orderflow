import { useEffect, useRef, useState, type FormEvent } from 'react'
import { ApiError, price, request } from './api'

type Destination = { recipient: string, street: string, city: string, region: string, pin: string }
type Address = Destination & { id: string }
export type Summary = { id: string, state: string, subtotalPaise: number, createdAt: string }
export type Order = Summary & {
  expiresAt: string, paymentState: string, address: Destination,
  items: { sku: string, name: string, quantity: number, unitPricePaise: number }[],
  shipment?: { trackingCode: string, shippedAt: string, deliveredAt?: string, returnedAt?: string } | null,
  events: { eventType: string, occurredAt: string }[]
}

export function auth(token: string, method = 'GET', body?: object): RequestInit {
  return {
    method, headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
    ...(body ? { body: JSON.stringify(body) } : {}),
  }
}

function explain(e: unknown) {
  if (e instanceof ApiError && e.status === 409) return 'Cart, stock or order state changed. Review the latest details.'
  if (e instanceof ApiError && e.status === 401) return 'Session expired. Sign in again.'
  return 'Request could not be confirmed. Retry the same request or check your order history.'
}

export const titleCase = (state: string) => state.toLowerCase().replaceAll('_', ' ')

export function Checkout({ token, version, subtotal, onOrder }: {
  token: string, version: number, subtotal: number, onOrder: (id: string) => void
}) {
  const [addresses, setAddresses] = useState<Address[]>()
  const [selected, setSelected] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [attempted, setAttempted] = useState(false)
  const key = useRef(crypto.randomUUID())
  useEffect(() => {
    const ac = new AbortController()
    request<Address[]>('me/addresses', { ...auth(token), signal: ac.signal })
      .then(items => { if (!ac.signal.aborted) { setAddresses(items); setSelected(items[0]?.id ?? '') } })
      .catch(e => { if (!ac.signal.aborted) setError(explain(e)) })
    return () => ac.abort()
  }, [token])

  async function createAddress(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = e.currentTarget
    const input = Object.fromEntries(new FormData(form))
    setBusy(true); setError('')
    try {
      const saved = await request<Address>('me/addresses', auth(token, 'POST', input))
      setAddresses(items => [...(items ?? []), saved]); setSelected(saved.id)
      form.reset()
    } catch (e) { setError(explain(e)) }
    finally { setBusy(false) }
  }

  async function place() {
    setBusy(true); setError(''); setAttempted(true)
    try {
      const result = await request<Order>('me/orders', auth(token, 'POST', {
        idempotencyKey: key.current, cartVersion: version, addressId: selected,
      }))
      onOrder(result.id)
    } catch (e) { setError(explain(e)) }
    finally { setBusy(false) }
  }

  return <div className="grid gap-4 p-7">
    <h2 id="title">Checkout</h2>
    <strong>Total {price(subtotal)}</strong>
    <p>Use a synthetic delivery address and a simulated payment. No money is transferred.</p>
    {error && <p role="alert">{error}</p>}
    {!addresses ? <p role="status">Loading saved addresses…</p> : <>
      {!!addresses.length && <label>Delivery address
        <select className="block w-full" value={selected} onChange={e => setSelected(e.target.value)} disabled={busy || attempted}>
          {addresses.map(a => <option key={a.id} value={a.id}>{a.recipient} · {a.city} · {a.pin}</option>)}
        </select>
      </label>}
      {!attempted && <details open={!addresses.length}>
        <summary>Add a delivery address</summary>
        <form className="grid gap-3 pt-3" onSubmit={createAddress}>
          {([
            ['recipient', 'Recipient', 80], ['street', 'Street', 200], ['city', 'City', 80],
            ['region', 'State', 80], ['pin', 'PIN code', 6],
          ] as const).map(([name, label, max]) => <label key={name}>{label}
            <input name={name} required maxLength={max} pattern={name === 'pin' ? '[1-9][0-9]{5}' : undefined} />
          </label>)}
          <button className="outline-btn" disabled={busy}>Save address</button>
        </form>
      </details>}
      <button className="primary" disabled={busy || !selected} onClick={place}>{attempted ? 'Retry same order' : 'Place order'}</button>
    </>}
  </div>
}

export function OrderHistory({ token, initialId }: { token: string, initialId?: string }) {
  const [id, setId] = useState(initialId)
  const [orders, setOrders] = useState<Summary[]>()
  const [order, setOrder] = useState<Order>()
  const [page, setPage] = useState(0)
  const [reload, setReload] = useState(0)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => {
    const ac = new AbortController()
    setError(''); setOrder(undefined); setOrders(undefined)
    const options = { ...auth(token), signal: ac.signal }
    if (id) {
      request<Order>('me/orders/' + id, options).then(value => {
        if (!ac.signal.aborted) setOrder(value)
      }).catch(e => { if (!ac.signal.aborted) setError(explain(e)) })
    } else {
      request<Summary[]>('me/orders?page=' + page + '&size=20', options).then(value => {
        if (!ac.signal.aborted) setOrders(value)
      }).catch(e => { if (!ac.signal.aborted) setError(explain(e)) })
    }
    return () => ac.abort()
  }, [token, id, page, reload])

  async function action(path: string, outcome?: string) {
    if (!id || busy) return
    setBusy(true); setError('')
    try {
      await request('me/orders/' + id + path, auth(token, 'PUT', outcome ? { outcome } : undefined))
      setReload(n => n + 1)
    } catch (e) { setError(explain(e)) }
    finally { setBusy(false) }
  }

  return <div className="grid gap-4 p-7">
    <h2 id="title">{id ? 'Order details' : 'Your orders'}</h2>
    {id && <button className="outline-btn" disabled={busy} onClick={() => setId(undefined)}>Order history</button>}
    {error && <p role="alert">{error}</p>}
    <button disabled={busy} onClick={() => setReload(n => n + 1)}>Refresh status</button>
    {!id && (orders ? <>
      {!orders.length && <p>No orders on this page.</p>}
      {orders.map(o => <button className="outline-btn text-left" key={o.id} onClick={() => setId(o.id)}>
        <span className="block capitalize">{titleCase(o.state)} · {price(o.subtotalPaise)}</span>
        <small>{o.id}</small>
      </button>)}
      <div className="flex justify-between">
        <button disabled={page === 0} onClick={() => setPage(n => n - 1)}>Previous</button>
        <span>Page {page + 1}</span>
        <button disabled={orders.length < 20} onClick={() => setPage(n => n + 1)}>Next</button>
      </div>
    </> : !error && <p role="status">Loading orders…</p>)}
    {id && (order ? <>
      <strong className="capitalize" aria-live="polite">Status: {titleCase(order.state)}</strong>
      <strong>{price(order.subtotalPaise)}</strong>
      <p>Payment: {titleCase(order.paymentState)}</p>
      <ul>{order.items.map(line => <li key={line.sku}>{line.name} × {line.quantity} · {price(line.quantity * line.unitPricePaise)}</li>)}</ul>
      <p>{order.address.recipient} · {order.address.street}, {order.address.city}, {order.address.region} {order.address.pin}</p>
      {order.shipment && <section className="grid gap-1">
        <h3 className="font-semibold">Shipment tracking</h3>
        <p className="break-all">Tracking code: {order.shipment.trackingCode}</p>
        <p>Dispatched: {new Date(order.shipment.shippedAt).toLocaleString()}</p>
        {order.shipment.deliveredAt && <p>Delivered: {new Date(order.shipment.deliveredAt).toLocaleString()}</p>}
        {order.shipment.returnedAt && <p>Returned: {new Date(order.shipment.returnedAt).toLocaleString()}</p>}
      </section>}
      {order.state === 'AWAITING_PAYMENT' && <>
        <p>Reservation expires {new Date(order.expiresAt).toLocaleString()}.</p>
        {order.paymentState === 'NOT_STARTED' ? <>
          <button disabled={busy} className="primary" onClick={() => action('/payment', 'SUCCESS')}>Simulate payment success</button>
          <button disabled={busy} className="outline-btn" onClick={() => action('/payment', 'REJECTED')}>Simulate rejection</button>
          <button disabled={busy} className="outline-btn" onClick={() => action('/payment', 'TIMEOUT')}>Simulate timeout</button>
        </> : order.paymentState === 'PENDING' && <>
          <button disabled={busy} className="primary" onClick={() => action('/payment/completion', 'SUCCESS')}>Resolve payment successfully</button>
          <button disabled={busy} onClick={() => action('/payment/completion', 'REJECTED')}>Resolve payment as rejected</button>
        </>}
      </>}
      {order.state === 'AWAITING_PAYMENT' && <button disabled={busy} className="outline-btn" onClick={() => action('/cancel')}>Cancel unpaid order</button>}
      {order.state === 'DELIVERED' && <button disabled={busy} className="outline-btn" onClick={() => action('/return')}>Request return</button>}
      {order.state === 'PAID' && <button disabled={busy} className="outline-btn" onClick={() => action('/refund')}>Simulate cancellation and refund</button>}
      <OrderExplanation key={id} token={token} orderId={id} />
      <h3 className="font-semibold">Activity</h3>
      <ul className="grid gap-2">{order.events.map((event, i) => <li key={i} className="border-b border-black/15 pb-2">
        <span className="capitalize">{titleCase(event.eventType)}</span>
        <small className="block">{new Date(event.occurredAt).toLocaleString()}</small>
      </li>)}</ul>
    </> : !error && <p role="status">Loading order…</p>)}
  </div>
}

type Explanation = {
  summary: string
  highlight?: string
  evidence?: { eventType: string, occurredAt: string }
}

function OrderExplanation({ token, orderId }: { token: string, orderId: string }) {
  const [result, setResult] = useState<Explanation>()
  const [status, setStatus] = useState<'idle' | 'pending' | 'failed'>('idle')
  const active = useRef<AbortController>(null)
  useEffect(() => () => active.current?.abort(), [])

  async function load() {
    if (status === 'pending') return
    const controller = new AbortController()
    active.current = controller
    setStatus('pending')
    setResult(undefined)
    try {
      const response = await request<Explanation>('me/orders/' + encodeURIComponent(orderId) + '/explanation',
        { ...auth(token, 'POST'), signal: controller.signal })
      if (!controller.signal.aborted) {
        setResult(response)
        setStatus('idle')
      }
    } catch {
      if (!controller.signal.aborted) setStatus('failed')
    }
  }

  return <section className="grid gap-2">
    <button className="outline-btn" disabled={status === 'pending'} onClick={load}>Explain order status</button>
    {status === 'pending' && <p role="status">Reviewing order activity…</p>}
    {status === 'failed' && <p role="status">The assistant is unavailable. Order activity is shown below.</p>}
    {result && <div aria-live="polite">
      <p>{result.summary}</p>
      {result.evidence && result.highlight && <p>{result.highlight}{' '}
        <time dateTime={result.evidence.occurredAt}>{new Date(result.evidence.occurredAt).toLocaleString()}</time>
      </p>}
    </div>}
  </section>
}
