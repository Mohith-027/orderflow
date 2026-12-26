import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { App } from './App'
import { Checkout, OrderHistory } from './Checkout'
import { Cart } from './Cart'
import { ShoppingAssistant } from './ShoppingAssistant'
import { PolicySupport } from './PolicySupport'
import { OperationsAssistant } from './OperationsAssistant'

const pen = { sku: 'PEN-01', name: 'Ballpoint pen', unitPricePaise: 1575, category: 'stationery', version: 0 }
const page = { items: [pen], total: 1, page: 0, size: 12 }
const json = (value: unknown, status = 200) => Response.json(value, { status })
const fetchApi = vi.fn<(url: string, options: RequestInit) => Promise<Response>>()

beforeEach(() => {
  vi.stubGlobal('fetch', fetchApi)
  HTMLDialogElement.prototype.showModal = function () { this.open = true }
  HTMLDialogElement.prototype.close = function () { this.open = false }
})
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  fetchApi.mockReset()
})

test('encodes filters, resets pagination and loads a fresh product price', async () => {
  fetchApi.mockImplementation(async url => {
    if (url.endsWith('/categories')) return json(['stationery'])
    if (url.endsWith('/products/PEN-01')) return json({ ...pen, unitPricePaise: 1800 })
    if (url.includes('q=pen+%26+pad')) return json({ ...page, items: [], total: 0 })
    return json({ ...page, total: 13, page: url.includes('page=1') ? 1 : 0 })
  })
  const user = userEvent.setup()
  render(<App />)
  await user.click(await screen.findByText('Next'))
  await screen.findByText(/Page 2 of 2/)
  await user.click(screen.getByText('stationery', { selector: 'button' }))
  await screen.findByText(/Page 1 of 2/)
  await user.selectOptions(screen.getByLabelText('Sort products'), 'PRICE_ASC')
  await user.type(screen.getByRole('searchbox'), 'pen & pad{Enter}')
  await screen.findByText(/No matching items/)
  expect(fetchApi.mock.calls.at(-1)?.[0]).toBe('/api/v1/products?q=pen+%26+pad&sort=PRICE_ASC&page=0&size=12&category=stationery')
  await user.click(screen.getByText('Reset filters'))
  await user.click(await screen.findByText('₹15.75'))
  const dialog = within(screen.getByRole('dialog'))
  await dialog.findByText('₹18.00 per item')
  await user.click(dialog.getByLabelText('Close'))
  expect(screen.queryByRole('dialog')).toBeNull()
})

test('recovers from catalogue failure and ignores a late response', async () => {
  let resolveSlow!: (response: Response) => void
  const slow = new Promise<Response>(resolve => { resolveSlow = resolve })
  fetchApi.mockResolvedValueOnce(json([])).mockResolvedValueOnce(json({}, 503))
    .mockReturnValueOnce(slow).mockResolvedValueOnce(json(page))
  const user = userEvent.setup()
  render(<App />)
  await user.click(await screen.findByText('Try again'))
  await user.type(screen.getByRole('searchbox'), 'pen{Enter}')
  await screen.findByText(pen.name)
  resolveSlow(json({ ...page, items: [] }))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.getByText(pen.name)).toBeTruthy()
})

test('handles rejected login, sends the bearer only to me and signs out', async () => {
  const token = crypto.randomUUID()
  fetchApi.mockResolvedValueOnce(json([])).mockResolvedValueOnce(json(page))
    .mockResolvedValueOnce(json({}, 401)).mockResolvedValueOnce(json({ accessToken: token, expiresIn: 900 }))
    .mockResolvedValueOnce(json({ email: 'demo@example.test', role: 'CUSTOMER' }))
  const user = userEvent.setup()
  render(<App />)
  await user.click(screen.getByText('Sign in'))
  const form = within(screen.getByRole('dialog'))
  await user.type(form.getByLabelText('Email'), 'demo@example.test')
  await user.type(form.getByLabelText('Password'), crypto.randomUUID())
  const submit = form.getByRole('button', { name: 'Sign in' })
  await user.click(submit)
  await form.findByText(/Check your email/)
  await user.click(submit)
  await screen.findByText('demo@example.test')
  expect(fetchApi.mock.calls[4]).toMatchObject(['/api/v1/me', { headers: { Authorization: 'Bearer ' + token } }])
  expect(fetchApi.mock.calls.slice(0, 4).every(([, options]) => !new Headers(options.headers).has('Authorization'))).toBe(true)
  expect(localStorage.length + sessionStorage.length).toBe(0)
  await user.click(screen.getByText('Sign out'))
  expect(screen.queryByText('demo@example.test')).toBeNull()
})

test('dismissing the dialog cancels a late sign-in', async () => {
  let complete!: (response: Response) => void
  const pending = new Promise<Response>(resolve => { complete = resolve })
  fetchApi.mockResolvedValueOnce(json([])).mockResolvedValueOnce(json(page))
    .mockResolvedValueOnce(json({ accessToken: crypto.randomUUID(), expiresIn: 900 })).mockReturnValueOnce(pending)
  const user = userEvent.setup()
  render(<App />)
  await user.click(screen.getByText('Sign in'))
  const form = within(screen.getByRole('dialog'))
  await user.type(form.getByLabelText('Email'), 'late@example.test')
  await user.type(form.getByLabelText('Password'), crypto.randomUUID())
  await user.click(form.getByRole('button', { name: 'Sign in' }))
  await user.click(form.getByLabelText('Close'))
  complete(json({ email: 'late@example.test', role: 'CUSTOMER' }))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.queryByText('late@example.test')).toBeNull()
  expect(screen.getByText('Sign in')).toBeTruthy()
})

test('requires price review and does not retry a conflicting cart write', async () => {
  const token = crypto.randomUUID()
  const basket = { version: 7, subtotalPaise: 3150, items: [{ ...pen, quantity: 2, priceChanged: true }] }
  fetchApi.mockResolvedValueOnce(json(basket)).mockResolvedValueOnce(json({}, 409))
  const user = userEvent.setup()
  render(<Cart token={token} />)
  await screen.findByText('Subtotal ₹31.50')
  expect(screen.getByLabelText('Increase Ballpoint pen')).toHaveProperty('disabled', true)
  await user.click(screen.getByText('Accept updated prices'))
  await screen.findByText(/Reopen the cart/)
  expect(fetchApi).toHaveBeenCalledTimes(2)
  const [url, options] = fetchApi.mock.calls[1]
  expect(url).toBe('/api/v1/me/cart')
  expect(options.method).toBe('PUT')
  expect(new Headers(options.headers).get('Authorization')).toBe('Bearer ' + token)
  expect(JSON.parse(String(options.body))).toEqual({
    version: 7, items: [{ sku: pen.sku, quantity: 2, expectedUnitPricePaise: 1575 }],
  })
})


test('retries an uncertain order placement using the original idempotency key', async () => {
  const token = crypto.randomUUID()
  const address = { id: crypto.randomUUID(), city: 'Demo City', pin: '500001', recipient: 'Demo' }
  const order = { id: crypto.randomUUID() }
  const onOrder = vi.fn()
  fetchApi.mockResolvedValueOnce(json([address]))
    .mockRejectedValueOnce(new Error('Network lost'))
    .mockResolvedValueOnce(json(order))
  const user = userEvent.setup()
  render(<Checkout token={token} version={3} subtotal={3150} onOrder={onOrder} />)
  await user.click(await screen.findByText('Place order'))
  await screen.findByText(/Request could not be confirmed/)
  expect(screen.getByLabelText('Delivery address')).toHaveProperty('disabled', true)
  await user.click(screen.getByText('Retry same order'))
  expect(fetchApi.mock.calls[1][1].body).toBe(fetchApi.mock.calls[2][1].body)
  expect(onOrder).toHaveBeenCalledWith(order.id)
})

test('operator dashboard handles empty orders, service failure and forbidden access', async () => {
  const { Admin } = await import('./Admin')
  fetchApi.mockResolvedValueOnce(json([])).mockResolvedValueOnce(json({}, 503)).mockResolvedValueOnce(json({}, 403))
  const user = userEvent.setup()
  render(<Admin token={crypto.randomUUID()} />)
  await screen.findByText('No orders on this page.')
  await user.click(screen.getByText('Refresh'))
  await screen.findByText(/Unable to complete/)
  await user.click(screen.getByText('Refresh'))
  await screen.findByText(/Operator access required/)
})

test('operator edits product and stock with server versions', async () => {
  const { Admin } = await import('./Admin')
  const stock = { sku: pen.sku, onHand: 10, reserved: 2, available: 8, version: 4 }
  fetchApi.mockImplementation(async (url, options) => {
    if (options.method === 'PUT') return json({})
    if (url.includes('/admin/orders')) return json([])
    if (url.includes('/products?')) return json(page)
    if (url.includes('/admin/inventory')) return json(stock)
    return json(pen)
  })
  const user = userEvent.setup()
  render(<Admin token={crypto.randomUUID()} />)
  await user.click(screen.getByText('Products & inventory'))
  await user.click(await screen.findByText(/Ballpoint pen/))
  await screen.findByText('Reserved: 2 · Available: 8')
  await user.clear(screen.getByLabelText('Unit price (paise)'))
  await user.type(screen.getByLabelText('Unit price (paise)'), '2000')
  await user.click(screen.getByText('Save product'))
  await screen.findByText('Reserved: 2 · Available: 8')
  await user.clear(screen.getByLabelText('On hand'))
  await user.type(screen.getByLabelText('On hand'), '20')
  await user.click(screen.getByText('Save stock'))
  const writes = fetchApi.mock.calls.filter(([, options]) => options.method === 'PUT')
  expect(writes.map(([url, options]) => [url, JSON.parse(String(options.body))])).toEqual([
    ['/api/v1/admin/products/PEN-01', { name: pen.name, category: pen.category, unitPricePaise: 2000, version: 0 }],
    ['/api/v1/admin/inventory/PEN-01', { onHand: 20, version: 4 }],
  ])
})

test('notification feed retries network errors and links to an order', async () => {
  const { Notifications } = await import('./Notifications')
  const openOrder = vi.fn()
  const id = crypto.randomUUID()
  fetchApi.mockResolvedValueOnce(json({}, 503)).mockResolvedValueOnce(json([{
    eventId: 1, orderId: id, eventType: 'ORDER_SHIPPED', occurredAt: new Date().toISOString(),
    deliveredAt: new Date().toISOString(),
  }]))
  const user = userEvent.setup()
  render(<Notifications token={crypto.randomUUID()} openOrder={openOrder} />)
  await screen.findByText('Notifications unavailable.')
  await user.click(screen.getByText('Refresh notifications'))
  await user.click(await screen.findByText('order shipped'))
  expect(openOrder).toHaveBeenCalledWith(id)
})

test('shopping assistant recovers from an outage and opens a grounded result', async () => {
  const token = crypto.randomUUID()
  const openProduct = vi.fn()
  fetchApi.mockResolvedValueOnce(json({}, 503)).mockResolvedValueOnce(json({ products: [pen] }))
  const user = userEvent.setup()

  render(<ShoppingAssistant token={token} openProduct={openProduct} />)
  await user.type(screen.getByLabelText('What are you looking for?'), 'a low-cost pen')
  await user.click(screen.getByRole('button', { name: 'Find products' }))
  expect((await screen.findByRole('alert')).textContent).toContain('assistant is unavailable')
  await user.click(screen.getByRole('button', { name: 'Find products' }))
  await user.click(await screen.findByRole('button', { name: /Ballpoint pen.*₹15.75/ }))

  expect(openProduct).toHaveBeenCalledWith('PEN-01')
  expect(fetchApi.mock.calls[1]).toMatchObject(['/api/v1/me/assistant/recommendations', {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + token },
    body: JSON.stringify({ question: 'a low-cost pen' }),
  }])
})

test('order explanation can fail while the recorded activity remains visible', async () => {
  const id = crypto.randomUUID()
  const token = crypto.randomUUID()
  const occurredAt = '2026-12-26T10:00:00Z'
  const event = { eventType: 'PAYMENT_TIMEOUT', occurredAt }
  fetchApi.mockResolvedValueOnce(json({
    id, state: 'AWAITING_PAYMENT', paymentState: 'PENDING', subtotalPaise: 12500, expiresAt: occurredAt,
    items: [], address: { recipient: 'Demo', street: 'Example Lane', city: 'Demo', region: 'Demo', pin: '500001' },
    events: [event],
  })).mockResolvedValueOnce(json({}, 503)).mockResolvedValueOnce(json({
    summary: 'The order is awaiting payment confirmation.', highlight: 'The initial payment response timed out.',
    evidence: event,
  }))
  const user = userEvent.setup()
  render(<OrderHistory token={token} initialId={id} />)
  const button = await screen.findByRole('button', { name: 'Explain order status' })
  await user.click(button)
  await screen.findByText(/assistant is unavailable/)
  expect(screen.getByText('payment timeout')).toBeTruthy()
  await user.click(button)
  await screen.findByText(/initial payment response timed out/)
  expect(fetchApi.mock.calls[2]).toMatchObject(['/api/v1/me/orders/' + id + '/explanation', {
    method: 'POST', headers: { Authorization: 'Bearer ' + token },
  }])
})

test('operations summary submits the selected window and renders stock evidence', async () => {
  const token = crypto.randomUUID()
  fetchApi.mockResolvedValueOnce(json({
    focus: 'INVENTORY', salesSummary: 'Seven simulated orders.', inventorySummary: 'One SKU is out of stock.',
    evidence: { from: '2026-11-26T10:00:00Z', asOf: '2026-12-26T10:00:00Z',
      lowStockItems: [{ sku: 'PEN-01', available: 0 }] },
  }))
  const user = userEvent.setup()
  render(<OperationsAssistant token={token} />)
  await user.selectOptions(screen.getByLabelText('Sales window'), '30')
  await user.click(screen.getByRole('button', { name: 'Summarise operations' }))
  expect(await screen.findByText('PEN-01 · 0 available')).toBeTruthy()
  expect(fetchApi.mock.calls[0]).toMatchObject(['/api/v1/admin/assistant/operations?days=30', {
    method: 'POST', headers: { Authorization: 'Bearer ' + token },
  }])
})

test('policy support shows source evidence and abstains without a citation', async () => {
  fetchApi.mockResolvedValueOnce(json({ answer: "I couldn't find an applicable policy passage.", sources: [] }))
    .mockResolvedValueOnce(json({ answer: 'Returns are requested after delivery.', sources: [
      { id: 'return-eligibility', title: 'Return eligibility', passage: 'Returns are requested after delivery.' },
    ] }))
  const user = userEvent.setup()
  render(<PolicySupport token={crypto.randomUUID()} />)
  const input = screen.getByLabelText('Ask about a policy')
  const submit = screen.getByRole('button', { name: 'Find policy answer' })
  await user.type(input, 'Is there a helicopter policy?')
  await user.click(submit)
  await screen.findByText(/couldn't find an applicable policy passage/)
  expect(screen.queryByText(/Source ·/)).toBeNull()
  await user.clear(input)
  await user.type(input, 'When can I return an order?')
  await user.click(submit)
  expect(await screen.findByText('Source · Return eligibility')).toBeTruthy()
})
