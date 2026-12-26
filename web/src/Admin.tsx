import { useEffect, useState, type FormEvent } from 'react'
import { ApiError, price, request, type Product, type Results } from './api'
import { auth, titleCase, type Order, type Summary } from './Checkout'

import { OperationsAssistant } from './OperationsAssistant'

type Stock = { sku: string, onHand: number, reserved: number, available: number, version: number }

function message(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 401 || error.status === 403) return 'Operator access required. Sign in with an authorised account.'
    if (error.status === 409) return 'Record changed or action is invalid. Refresh before trying again.'
  }
  return 'Unable to complete the request. Refresh and try again.'
}

export function Admin({ token }: { token: string }) {
  const [showAssistant, setShowAssistant] = useState(false)
  const [tab, setTab] = useState<'orders' | 'products'>('orders')
  const [page, setPage] = useState(0)
  const [selection, setSelection] = useState('')
  const [orders, setOrders] = useState<Summary[]>()
  const [products, setProducts] = useState<Results>()
  const [order, setOrder] = useState<Order>()
  const [product, setProduct] = useState<Product>()
  const [stock, setStock] = useState<Stock>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    setError(''); setOrders(undefined); setProducts(undefined); setOrder(undefined); setProduct(undefined); setStock(undefined)
    const options = { ...auth(token), signal: controller.signal }
    async function load() {
      try {
        if (tab === 'orders') {
          if (selection) {
            const value = await request<Order>('admin/orders/' + selection, options)
            if (!controller.signal.aborted) setOrder(value)
          } else {
            const value = await request<Summary[]>('admin/orders?page=' + page + '&size=20', options)
            if (!controller.signal.aborted) setOrders(value)
          }
        } else if (selection) {
          const sku = encodeURIComponent(selection)
          const [item, inventory] = await Promise.all([
            request<Product>('products/' + sku, options),
            request<Stock>('admin/inventory/' + sku, options),
          ])
          if (!controller.signal.aborted) { setProduct(item); setStock(inventory) }
        } else {
          const value = await request<Results>('products?page=' + page + '&size=20', options)
          if (!controller.signal.aborted) setProducts(value)
        }
      } catch (e) { if (!controller.signal.aborted) setError(message(e)) }
    }
    void load()
    return () => controller.abort()
  }, [token, tab, page, selection, reload])

  async function mutate(path: string, input?: object) {
    setBusy(true); setError('')
    try { await request(path, auth(token, 'PUT', input)); setReload(n => n + 1) }
    catch (e) { setError(message(e)) }
    finally { setBusy(false) }
  }

  function edit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (!product) return
    const form = new FormData(e.currentTarget)
    void mutate('admin/products/' + encodeURIComponent(product.sku), {
      name: form.get('name'), category: form.get('category'), unitPricePaise: Number(form.get('price')), version: product.version,
    })
  }

  function adjust(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (!stock) return
    void mutate('admin/inventory/' + encodeURIComponent(stock.sku), {
      onHand: Number(new FormData(e.currentTarget).get('stock')), version: stock.version,
    })
  }

  const switchTo = (next: typeof tab) => { setSelection(''); setPage(0); setTab(next) }
  const state = order?.state
  const operation = state === 'PAID' ? ['dispatch', 'Dispatch order'] : state === 'SHIPPED' ? ['deliver', 'Mark delivered']
    : state === 'RETURN_REQUESTED' ? ['receive-return', 'Receive return and refund'] : undefined
  const loading = !error && !orders && !products && !order && !product
  return <div className="grid gap-4 p-7">
    <h2 id="title">Admin dashboard</h2>
    <div className="flex flex-wrap gap-2">
      <button className="outline-btn" disabled={busy} aria-pressed={tab === 'orders'} onClick={() => switchTo('orders')}>Manage orders</button>
      <button className="outline-btn" disabled={busy} aria-pressed={tab === 'products'} onClick={() => switchTo('products')}>Products & inventory</button>
      <button disabled={busy} onClick={() => setReload(n => n + 1)}>Refresh</button>
    </div>
    <button className="outline-btn" aria-expanded={showAssistant} onClick={() => setShowAssistant(open => !open)}>
      Operations assistant
    </button>
    {showAssistant && <OperationsAssistant token={token} />}
    {selection && <button disabled={busy} onClick={() => setSelection('')}>Back to list</button>}
    {error && <p role="alert">{error}</p>}
    {loading && <p role="status">Loading operator data…</p>}
    {orders && <>
      {!orders.length && <p>No orders on this page.</p>}
      {orders.map(item => <button className="outline-btn text-left break-all" key={item.id} onClick={() => setSelection(item.id)}>
        <span className="block capitalize">{titleCase(item.state)} · {price(item.subtotalPaise)}</span><small>{item.id}</small>
      </button>)}
    </>}
    {order && <>
      <p className="break-all">{order.id}</p>
      <strong className="capitalize">Status: {titleCase(order.state)}</strong>
      <p>{price(order.subtotalPaise)} · Payment: {titleCase(order.paymentState)}</p>
      {order.shipment && <p className="break-all">Tracking code: {order.shipment.trackingCode}</p>}
      <ul>{order.items.map(item => <li key={item.sku}>{item.name} × {item.quantity}</li>)}</ul>
      {operation && <button disabled={busy} className="primary" onClick={() => mutate('admin/orders/' + order.id + '/' + operation[0])}>{operation[1]}</button>}
      <h3 className="font-semibold">Activity</h3>
      <ul>{order.events.map((event, i) => <li key={i}>{titleCase(event.eventType)} · {new Date(event.occurredAt).toLocaleString()}</li>)}</ul>
    </>}
    {products && <>
      {!products.items.length && <p>No products on this page.</p>}
      {products.items.map(item => <button className="outline-btn text-left" key={item.sku} onClick={() => setSelection(item.sku)}>
        {item.name} · {price(item.unitPricePaise)}
      </button>)}
    </>}
    {product && stock && <>
      <h3 className="font-semibold">{product.sku}</h3>
      <form key={product.version + ':' + reload} className="grid gap-2" onSubmit={edit}>
        <label>Product name<input name="name" defaultValue={product.name} required maxLength={120} /></label>
        <label>Category<input name="category" defaultValue={product.category} required pattern="[a-z][a-z0-9-]{0,39}" /></label>
        <label>Unit price (paise)<input name="price" type="number" min={1} max={1000000000000} step={1} defaultValue={product.unitPricePaise} required /></label>
        <button className="primary" disabled={busy}>Save product</button>
      </form>
      <h3 className="font-semibold">Inventory</h3>
      <p>Reserved: {stock.reserved} · Available: {stock.available}</p>
      <form key={stock.version + ':' + reload} className="grid gap-2" onSubmit={adjust}>
        <label>On hand<input name="stock" type="number" min={stock.reserved} max={1000000000} step={1} defaultValue={stock.onHand} required /></label>
        <button className="primary" disabled={busy}>Save stock</button>
      </form>
    </>}
    {!selection && (orders || products) && <nav className="flex justify-between gap-2">
      <button disabled={busy || page === 0} onClick={() => setPage(n => n - 1)}>Previous</button>
      <span>Page {page + 1}</span>
      <button disabled={busy || (orders ? orders.length < 20 : (page + 1) * 20 >= products!.total)} onClick={() => setPage(n => n + 1)}>Next</button>
    </nav>}
  </div>
}
