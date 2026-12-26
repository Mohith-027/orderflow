import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Notifications } from './Notifications'
import { Admin } from './Admin'
import { Checkout, OrderHistory } from './Checkout'
import { Cart } from './Cart'
import { Account } from './Account'
import { price, request, type Product, type Results, type Session } from './api'
import { PolicySupport } from './PolicySupport'
import { ShoppingAssistant } from './ShoppingAssistant'
import { Illustration } from './Illustration'

function Modal({ close, children }: { close: () => void, children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return <dialog ref={ref} aria-labelledby="title" onCancel={close}>
    <button className="close" aria-label="Close" onClick={close}>×</button>
    {children}
  </dialog>
}

function useResource<T>(path: string) {
  const [retry, setRetry] = useState(0)
  const [result, setResult] = useState<{ key: string, value?: T }>()
  const key = path + ':' + retry
  useEffect(() => {
    const controller = new AbortController()
    request<T>(path, { signal: controller.signal }).then(value => {
      if (!controller.signal.aborted) setResult({ key, value })
    }).catch(() => {
      if (!controller.signal.aborted) setResult({ key })
    })
    return () => controller.abort()
  }, [path, key])
  const current = result?.key === key
  return { data: current ? result.value : undefined, failed: current && !result.value,
    reload: () => setRetry(n => n + 1) }
}

function Details({ sku, token, openCart }: { sku: string, token?: string, openCart: () => void }) {
  const { data, failed, reload } = useResource<Product>('products/' + encodeURIComponent(sku))
  if (!data) return <div className="p-8"><h2 id="title">{failed ? 'Item unavailable' : 'Loading item…'}</h2>
    {failed && <button onClick={reload}>Try again</button>}</div>
  return <>
    <Illustration sku={data.sku} />
    <div className="grid gap-3 p-7">
      <p className="eyebrow">{data.category}</p>
      <h2 id="title">{data.name}</h2>
      <strong>{price(data.unitPricePaise)} per item</strong>
      <p>Product code · {data.sku}</p>
      {token && <Cart token={token} product={data} openCart={openCart} />}
    </div>
  </>
}

const defaults = { q: '', category: '', sort: 'NAME', page: 0 }
export function App() {
  const [query, setQuery] = useState(defaults)
  const [search, setSearch] = useState('')
  const [session, setSession] = useState<Session>()
  const [modal, setModal] = useState<'account' | 'cart' | 'orders' | 'admin' | 'notifications' | 'assistant' | 'support' | { sku: string } | { version: number, subtotal: number } | { orderId: string }>()
  const categories = useResource<string[]>('categories')
  const params = new URLSearchParams({ q: query.q, sort: query.sort, page: String(query.page), size: '12' })
  if (query.category) params.set('category', query.category)
  const { data, failed, reload } = useResource<Results>('products?' + params)
  useEffect(() => {
    if (!session) return
    const timer = setTimeout(() => { setSession(undefined); setModal(undefined) }, session.expiresAt - Date.now())
    return () => clearTimeout(timer)
  }, [session])

  return <main className="mx-auto max-w-6xl px-5 sm:px-10">
    <header className="flex flex-wrap items-center justify-between gap-3 border-b border-black/15 py-5">
      <div className="brand flex items-center gap-1">
        <span aria-hidden="true">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5">
            <path d="M5 19 19 5M6 5h13v13" />
          </svg>
        </span>
        OrderFlow
      </div>
      {session ? <div className="flex flex-wrap items-center gap-3">
        <span className="break-all">{session.email}</span>
        {session.role === 'CUSTOMER' && <>
          <button className="outline-btn" onClick={() => setModal('assistant')}>Shopping assistant</button>
          <button className="outline-btn" onClick={() => setModal('support')}>Policy support</button>
          <button className="outline-btn" onClick={() => setModal('orders')}>Orders</button>
          <button className="outline-btn" onClick={() => setModal('notifications')}>Notifications</button>
          <button className="primary" onClick={() => setModal('cart')}>Cart</button>
        </>}
        {session.role === 'ADMIN' && <button className="outline-btn" onClick={() => setModal('admin')}>Admin dashboard</button>}
        <button className="outline-btn" onClick={() => { setSession(undefined); setModal(undefined) }}>Sign out</button>
      </div> : <button className="primary" onClick={() => setModal('account')}>Sign in</button>}
    </header>
    <section className="my-10 flex flex-wrap items-end justify-between gap-6 sm:my-14">
      <div><p className="eyebrow">OrderFlow / Store</p><h1>Shop the collection</h1></div>
      <form role="search" className="flex w-full gap-2 sm:w-90"
        onSubmit={e => { e.preventDefault(); setQuery({ ...query, q: search.trim(), page: 0 }) }}>
        <input type="search" aria-label="Search products" placeholder="Name or product code" maxLength={120}
          value={search} onChange={e => setSearch(e.target.value)} />
        <button className="primary">Search</button>
      </form>
    </section>
    <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
      <div className="flex flex-wrap gap-2" aria-label="Categories" role="group">
        {['', ...(categories.data ?? [])].map(category =>
          <button key={category} className="outline-btn capitalize" aria-pressed={query.category === category}
            onClick={() => setQuery({ ...query, category, page: 0 })}>{category || 'All items'}</button>)}
        {categories.failed && <button onClick={categories.reload}>Retry categories</button>}
      </div>
      <select aria-label="Sort products" value={query.sort}
        onChange={e => setQuery({ ...query, sort: e.target.value, page: 0 })}>
        <option value="NAME">Name · A–Z</option>
        <option value="PRICE_ASC">Price · Low to high</option>
        <option value="PRICE_DESC">Price · High to low</option>
      </select>
    </div>
    {query.q && <button className="mb-5 break-all" onClick={() => {
      setSearch(''); setQuery({ ...query, q: '', page: 0 })
    }}>Clear search “{query.q}” ×</button>}
    {failed ? <p role="alert">Catalogue unavailable. <button onClick={reload}>Try again</button></p>
      : !data ? <p role="status">Loading products…</p>
      : !data.items.length ? <p role="status">No matching items. <button onClick={() => {
        setSearch(''); setQuery(defaults)
      }}>Reset filters</button></p>
      : <ul className="grid gap-6 pb-10 sm:grid-cols-2 lg:grid-cols-3">
        {data.items.map(item => <li key={item.sku} className="min-w-0">
          <button className="product group w-full text-left" onClick={() => setModal({ sku: item.sku })}>
            <Illustration sku={item.sku} />
            <div className="eyebrow mt-5 mb-1">{item.category}</div>
            <div className="flex flex-wrap justify-between gap-2 text-lg">
              <strong className="group-hover:underline">{item.name}</strong>
              <span>{price(item.unitPricePaise)}</span>
            </div>
          </button>
        </li>)}
      </ul>}
    {data && data.total > data.size && <nav className="flex items-center justify-center gap-5 pb-10">
      <button disabled={!data.page} onClick={() => setQuery({ ...query, page: data.page - 1 })}>Previous</button>
      Page {data.page + 1} of {Math.ceil(data.total / data.size)}
      <button disabled={(data.page + 1) * data.size >= data.total}
        onClick={() => setQuery({ ...query, page: data.page + 1 })}>Next</button>
    </nav>}
    {modal && <Modal close={() => setModal(undefined)}>
      {modal === 'account' ? <Account onSuccess={user => { setSession(user); setModal(undefined) }} />
        : modal === 'cart' ? <div className="grid gap-5 p-7">
          <h2 id="title">Your cart</h2>
          {session && <Cart token={session.token} checkout={(version, subtotal) => setModal({ version, subtotal })} />}
        </div>
        : modal === 'support' && session?.role === 'CUSTOMER' ? <PolicySupport token={session.token} />
        : modal === 'assistant' && session?.role === 'CUSTOMER' ?
          <ShoppingAssistant token={session.token} openProduct={sku => setModal({ sku })} />
        : modal === 'notifications' && session?.role === 'CUSTOMER' ?
          <Notifications token={session.token} openOrder={orderId => setModal({ orderId })} />
        : modal === 'admin' && session?.role === 'ADMIN' ? <Admin token={session.token} />
        : modal === 'orders' && session ? <OrderHistory token={session.token} />
        : typeof modal === 'object' && 'version' in modal && session ?
          <Checkout token={session.token} version={modal.version} subtotal={modal.subtotal}
            onOrder={orderId => setModal(current => current === modal ? { orderId } : current)} />
        : typeof modal === 'object' && 'orderId' in modal && session ?
          <OrderHistory token={session.token} initialId={modal.orderId} />
        : typeof modal === 'object' && 'sku' in modal ? <Details sku={modal.sku} token={session?.role === 'CUSTOMER' ? session.token : undefined}
            openCart={() => setModal(current => current === modal ? 'cart' : current)} /> : null}
    </Modal>}
  </main>
}
