import { useEffect, useState } from 'react'
import { ApiError, price, request, type Product } from './api'

type Line = Pick<Product, 'name' | 'unitPricePaise' | 'sku'> & { quantity: number, priceChanged: boolean }
type Basket = { items: Line[], version: number, subtotalPaise: number }

function message(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 401) return 'Session expired. Please sign in again.'
    if (error.status === 409) return 'Your cart or a product changed. Reopen the cart and review prices.'
    if (error.status === 403) return 'Only customers can use a cart.'
  }
  return 'Cart unavailable. Reopen your cart to check its current contents.'
}

export function Cart({ token, product, openCart, checkout }: {
  token: string
  product?: Product
  openCart?: () => void
  checkout?: (version: number, subtotal: number) => void
}) {
  const [basket, setBasket] = useState<Basket>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    const controller = new AbortController()
    request<Basket>('me/cart', { headers: { Authorization: 'Bearer ' + token }, signal: controller.signal })
      .then(result => { if (!controller.signal.aborted) setBasket(result) })
      .catch(e => { if (!controller.signal.aborted) setError(message(e)) })
    return () => controller.abort()
  }, [token])

  async function save(items: Line[]) {
    if (!basket || busy) return
    setBusy(true)
    try {
      const saved = await request<Basket>('me/cart', {
        method: 'PUT',
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({
          version: basket.version,
          items: items.map(({ sku, quantity, unitPricePaise }) => ({ sku, quantity, expectedUnitPricePaise: unitPricePaise })),
        }),
      })
      setBasket(saved)
      openCart?.()
    } catch (e) {
      setError(message(e))
    } finally {
      setBusy(false)
    }
  }

  if (error) return <p role="alert">{error}</p>
  if (!basket) return <p role="status">Loading cart…</p>
  const { items } = basket
  const changed = items.some(line => line.priceChanged)
  const adjust = (sku: string, delta: number) => save(items.map(line => line.sku === sku
    ? { ...line, quantity: line.quantity + delta } : line))

  if (product) {
    const existing = items.find(line => line.sku === product.sku)
    if (changed || (existing && existing.unitPricePaise !== product.unitPricePaise)) {
      return <button className="outline-btn" onClick={openCart}>Review updated cart prices</button>
    }
    if (existing?.quantity === 99 || (!existing && items.length === 20)) {
      return <button className="outline-btn" onClick={openCart}>Limit reached · View cart</button>
    }
    return <button className="primary" disabled={busy} onClick={() => existing
      ? adjust(product.sku, 1) : save([...items, { ...product, quantity: 1, priceChanged: false }])}>
      {busy ? 'Adding…' : 'Add to cart'}
    </button>
  }

  if (!items.length) return <p role="status">Your cart is empty.</p>
  return <>
    <ul>{items.map(line => <li key={line.sku} className="grid gap-3 border-b border-black/15 py-4">
      <strong className="break-all">{line.name}</strong>
      <p>{price(line.unitPricePaise)} each {line.priceChanged && <b>· Price changed</b>}</p>
      <div className="flex flex-wrap items-center gap-4">
        <button className="outline-btn" aria-label={'Decrease ' + line.name}
          disabled={busy || changed || line.quantity === 1} onClick={() => adjust(line.sku, -1)}>−</button>
        <span>{line.quantity}</span>
        <button className="outline-btn" aria-label={'Increase ' + line.name}
          disabled={busy || changed || line.quantity === 99} onClick={() => adjust(line.sku, 1)}>+</button>
        <button disabled={busy} onClick={() => save(items.filter(item => item.sku !== line.sku))}
          aria-label={'Remove ' + line.name} hidden={items.some(item => item.sku !== line.sku && item.priceChanged)}>
          Remove
        </button>
      </div>
    </li>)}</ul>
    <strong aria-live="polite">Subtotal {price(basket.subtotalPaise)}</strong>
    {changed && <>
      <button className="primary" disabled={busy} onClick={() => save(items)}>Accept updated prices</button>
      <button disabled={busy} onClick={() => save(items.filter(line => !line.priceChanged))}>Remove repriced items</button>
    </>}
    {!changed && checkout && <button className="primary" disabled={busy} onClick={() => checkout(basket.version, basket.subtotalPaise)}>Checkout</button>}
    <p>Your cart saves items for seven days after each edit. It does not hold stock.</p>
  </>
}
