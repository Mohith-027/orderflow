import { useEffect, useRef, useState, type FormEvent } from 'react'
import { price, request, type Product } from './api'

type Pick = Omit<Product, 'version'>

export function ShoppingAssistant({ token, openProduct }: {
  token: string
  openProduct: (sku: string) => void
}) {
  const [question, setQuestion] = useState('')
  const [products, setProducts] = useState<Pick[]>()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState(false)
  const active = useRef<AbortController>(null)
  useEffect(() => () => active.current?.abort(), [])

  async function ask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending || !question.trim()) return

    const controller = new AbortController()
    active.current = controller
    setPending(true)
    setProducts(undefined)
    setError(false)
    try {
      const reply = await request<{ products: Pick[] }>('me/assistant/recommendations', {
        method: 'POST',
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({ question: question.trim() }),
        signal: controller.signal,
      })
      if (!controller.signal.aborted) setProducts(reply.products)
    } catch {
      if (!controller.signal.aborted) setError(true)
    } finally {
      if (!controller.signal.aborted) setPending(false)
    }
  }

  return <section className="grid gap-4 p-7">
    <h2 id="title">Shopping assistant</h2>
    <form className="grid gap-3" onSubmit={ask}>
      <label>What are you looking for?
        <input required maxLength={300} value={question} onChange={event => setQuestion(event.target.value)} />
      </label>
      <button className="primary" disabled={pending || !question.trim()}>Find products</button>
    </form>
    {pending && <p role="status">Looking for products…</p>}
    {error && <p role="alert">The assistant is unavailable. You can still search and shop the catalogue.</p>}
    {products?.length === 0 && <p role="status">No matching recommendations. Try a different description.</p>}
    {!!products?.length && <ul className="grid gap-2">
      {products.map(product => <li key={product.sku}>
        <button className="outline-btn w-full text-left" onClick={() => openProduct(product.sku)}>
          {product.name} · {price(product.unitPricePaise)}
        </button>
      </li>)}
    </ul>}
  </section>
}
