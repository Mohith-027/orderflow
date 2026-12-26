import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { chromium } from 'playwright-core'
import { preview } from 'vite'

const assistant = process.env.ORDERFLOW_SMOKE_ASSISTANT
assert([undefined, 'live', 'unavailable'].includes(assistant),
  'Set ORDERFLOW_SMOKE_ASSISTANT to live or unavailable.')
const operator = process.env.ORDERFLOW_SMOKE_ADMIN_EMAIL
const operatorPassword = process.env.ORDERFLOW_SMOKE_ADMIN_PASSWORD
if (process.env.CI || assistant) {
  assert(operator && operatorPassword, 'Provision a synthetic operator for this smoke test.')
}

const origin = process.env.ORDERFLOW_SMOKE_ORIGIN
const server = origin ? undefined : await preview({
  preview: { host: '127.0.0.1', port: 4173, strictPort: true },
})
let browser
try {
  browser = await chromium.launch({ executablePath: process.env.CHROME_BIN || '/usr/bin/google-chrome' })
  const page = await browser.newPage()
  page.setDefaultTimeout(10000)
  const checkoutTraceId = process.env.ORDERFLOW_SMOKE_TRACE_ID
  if (checkoutTraceId) {
    assert.match(checkoutTraceId, /^[0-9a-f]{32}$/)
    let sentTraceParent = false
    await page.route('**/api/v1/me/orders', async route => {
      if (sentTraceParent || route.request().method() !== 'POST') {
        await route.fallback()
        return
      }
      sentTraceParent = true
      await route.continue({ headers: {
        ...route.request().headers(),
        traceparent: `00-${checkoutTraceId}-0000000000000001-01`,
      } })
    })
  }

  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await page.goto(origin || 'http://127.0.0.1:4173/')
  await page.getByText('Notebook', { exact: true }).waitFor()
  for (const width of [1280, 375]) {
    await page.setViewportSize({ width, height: 820 })
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
    await page.getByRole('searchbox').fill('PEN-01')
    await page.getByRole('button', { name: 'Search', exact: true }).click()
    await page.getByText('Notebook', { exact: true }).waitFor({ state: 'hidden' })
    await page.getByText('Ballpoint pen').click()
    await page.getByRole('dialog').getByText('₹15.75 per item').waitFor()
    await page.keyboard.press('Escape')
    await page.getByRole('button', { name: /Clear search/ }).click()
    await page.getByText('Notebook', { exact: true }).waitFor()
  }
  const email = randomUUID() + '@example.test'
  const password = randomUUID()
  for (const action of ['Create account', 'Sign in']) {
    await page.getByRole('button', { name: 'Sign in' }).click()
    const dialog = page.getByRole('dialog')
    if (action === 'Create account') await dialog.getByText(action, { exact: true }).click()
    await dialog.getByLabel('Email').fill(email)
    await dialog.getByLabel('Password').fill(password)
    await dialog.getByRole('button', { name: action, exact: true }).click()
    await page.getByText(email).waitFor()
    if (action === 'Create account') {
      if (assistant) {
        await page.getByRole('button', { name: 'Shopping assistant' }).click()
        await dialog.getByLabel('What are you looking for?').fill('I want a notebook. Recommend only the Notebook BOOK-01.')
        await dialog.getByRole('button', { name: 'Find products' }).click()
        if (assistant === 'live') {
          await dialog.getByRole('button', { name: 'Notebook · ₹125.00' }).waitFor()
        } else {
          await dialog.getByText('The assistant is unavailable. You can still search and shop the catalogue.').waitFor()
        }
        await dialog.getByLabel('Close').click()

        await page.getByRole('button', { name: 'Policy support' }).click()
        await dialog.getByLabel('Ask about a policy').fill('In the OrderFlow demo can a signed-in customer request a return after delivery?')
        await dialog.getByRole('button', { name: 'Find policy answer' }).click()
        if (assistant === 'live') {
          await dialog.getByText('Source · Return eligibility', { exact: true }).click()
          await dialog.locator('details[open]').getByText(/a signed-in customer can request a return after delivery/).waitFor()
        } else {
          await dialog.getByText('Policy support is unavailable. You can still view your order activity.').waitFor()
        }
        await dialog.getByLabel('Close').click()
      }
      await page.getByText('Ballpoint pen').click()
      await dialog.getByRole('button', { name: 'Add to cart' }).click()
      await dialog.getByText('Subtotal ₹15.75').waitFor()
      await dialog.getByLabel('Increase Ballpoint pen').click()
      await dialog.getByText('Subtotal ₹31.50').waitFor()
    } else {
      await page.getByRole('button', { name: 'Cart', exact: true }).click()
      await dialog.getByText('Subtotal ₹31.50').waitFor()
      await dialog.getByRole('button', { name: 'Checkout', exact: true }).click()
      await dialog.getByLabel('Recipient').fill('Demo Customer')
      await dialog.getByLabel('Street').fill('1 Example Lane')
      await dialog.getByLabel('City', { exact: true }).fill('Demo City')
      await dialog.getByLabel('State', { exact: true }).fill('Demo')
      await dialog.getByLabel('PIN code').fill('500001')
      await dialog.getByRole('button', { name: 'Save address' }).click()
      await dialog.getByRole('button', { name: 'Place order' }).click()
      await dialog.getByText('Status: awaiting payment').waitFor()
      await dialog.getByRole('button', { name: 'Simulate timeout' }).click()
      await dialog.getByText('Payment: pending').waitFor()
      if (assistant) {
        await dialog.getByRole('button', { name: 'Explain order status' }).click()
        const explanation = assistant === 'live'
          ? 'The order is awaiting payment confirmation.'
          : 'The assistant is unavailable. Order activity is shown below.'
        await dialog.getByText(explanation, { exact: true }).waitFor()
      }
      await dialog.getByRole('button', { name: 'Resolve payment successfully' }).click()
      await dialog.getByText('Status: paid', { exact: true }).waitFor()
      await dialog.getByRole('button', { name: 'Simulate cancellation and refund' }).click()
      await dialog.getByText('Status: refunded', { exact: true }).waitFor()
      await dialog.getByRole('button', { name: 'Order history' }).click()
      await dialog.getByText('refunded · ₹31.50', { exact: true }).waitFor()
      await dialog.getByLabel('Close').click()
      await page.getByText('Ballpoint pen', { exact: true }).click()
      await dialog.getByRole('button', { name: 'Add to cart' }).click()
      await dialog.getByText('Subtotal ₹15.75').waitFor()
      await dialog.getByRole('button', { name: 'Checkout', exact: true }).click()
      await dialog.getByRole('button', { name: 'Place order' }).click()
      await dialog.getByRole('button', { name: 'Simulate rejection' }).click()
      await dialog.getByText('Status: payment failed', { exact: true }).waitFor()
      await dialog.getByText('Payment: rejected', { exact: true }).waitFor()
      await dialog.getByRole('button', { name: 'Order history' }).click()
      await dialog.getByText('payment failed · ₹15.75', { exact: true }).waitFor()
    }
    await dialog.getByLabel('Close').click()
    await page.getByRole('button', { name: 'Sign out' }).click()
  }
  // CI provisions a synthetic operator in the disposable database.
  if (operator && operatorPassword) {
    const dialog = page.getByRole('dialog')
    const signIn = async (mail, pass) => {
      await page.getByRole('button', { name: 'Sign in' }).click()
      await dialog.getByLabel('Email').fill(mail)
      await dialog.getByLabel('Password').fill(pass)
      await dialog.getByRole('button', { name: 'Sign in', exact: true }).click()
      await page.getByText(mail, { exact: true }).waitFor()
    }
    const signOut = async () => {
      await dialog.getByLabel('Close').click()
      await page.getByRole('button', { name: 'Sign out' }).click()
    }
    await signIn(email, password)
    await page.getByText('Ballpoint pen', { exact: true }).click()
    await dialog.getByRole('button', { name: 'Add to cart' }).click()
    await dialog.getByText('Subtotal ₹15.75').waitFor()
    await dialog.getByLabel('Close').click()
    await page.getByRole('button', { name: 'Cart', exact: true }).click()
    await dialog.getByRole('button', { name: 'Checkout', exact: true }).click()
    // Let the real backend commit, then drop the response to simulate a lost connection.
    const ordersUrl = '**/api/v1/me/orders'
    let firstOrderId
    await page.route(ordersUrl, async route => {
      const response = await route.fetch()
      if (response.ok()) firstOrderId = (await response.json()).id
      await route.abort('connectionreset')
    }, { times: 1 })
    await dialog.getByRole('button', { name: 'Place order' }).click()
    await dialog.getByText(/Request could not be confirmed/).waitFor()
    assert(firstOrderId, 'The order must exist before dropping the first response')
    const retryResponse = page.waitForResponse(response =>
      new URL(response.url()).pathname === '/api/v1/me/orders' && response.request().method() === 'POST')
    await dialog.getByRole('button', { name: 'Retry same order' }).click()
    const retried = await retryResponse
    assert(retried.ok())
    assert.equal((await retried.json()).id, firstOrderId)
    await dialog.getByText('Status: awaiting payment').waitFor()
    await dialog.getByRole('button', { name: 'Simulate payment success' }).click()
    await dialog.getByText('Status: paid', { exact: true }).waitFor()
    await signOut()
    await signIn(operator, operatorPassword)
    await page.getByRole('button', { name: 'Admin dashboard' }).click()
    if (assistant) {
      const operations = dialog.getByRole('button', { name: 'Operations assistant' })
      await operations.click()
      await dialog.getByRole('button', { name: 'Summarise operations' }).click()
      if (assistant === 'live') {
        await dialog.getByText('3 orders and 2 captured payments, with INR 15.75 net after INR 31.50 in refunds.').waitFor()
        await dialog.getByText(/tracked SKUs are out of stock/).waitFor()
      } else {
        await dialog.getByText('The assistant is unavailable. Orders and inventory remain accessible.').waitFor()
      }
      await operations.click()
    }
    await dialog.getByText('paid · ₹15.75', { exact: true }).click()
    await dialog.getByRole('button', { name: 'Dispatch order' }).click()
    await dialog.getByText('Status: shipped', { exact: true }).waitFor()
    const tracking = await dialog.getByText(/Tracking code: DEMO-/).textContent()
    await dialog.getByRole('button', { name: 'Mark delivered' }).click()
    await dialog.getByText('Status: delivered', { exact: true }).waitFor()
    await signOut()
    await signIn(email, password)
    await page.getByRole('button', { name: 'Orders', exact: true }).click()
    await dialog.getByText('delivered · ₹15.75', { exact: true }).click()
    await dialog.getByText(tracking, { exact: true }).waitFor()
    await dialog.getByRole('button', { name: 'Request return' }).click()
    await dialog.getByText('Status: return requested', { exact: true }).waitFor()
    await signOut()
    await signIn(operator, operatorPassword)
    await page.getByRole('button', { name: 'Admin dashboard' }).click()
    await dialog.getByText('return requested · ₹15.75', { exact: true }).click()
    await dialog.getByRole('button', { name: 'Receive return and refund' }).click()
    await dialog.getByText('Status: refunded', { exact: true }).waitFor()
    await signOut()
    await signIn(email, password)
    await page.getByRole('button', { name: 'Orders', exact: true }).click()
    await dialog.getByText('refunded · ₹15.75', { exact: true }).click()
    await dialog.getByText('Payment: refunded').waitFor()
    await dialog.getByText(/Returned:/).waitFor()
    await signOut()
    if (process.env.ORDERFLOW_EVENTS_ENABLED === 'true') {
      await signIn(email, password)
      await page.getByRole('button', { name: 'Notifications', exact: true }).click()
      const delivered = dialog.getByText('order delivered', { exact: true })
      for (let i = 0; i < 30 && !await delivered.isVisible(); i++) {
        await dialog.getByRole('button', { name: 'Refresh notifications' }).click()
        await page.waitForTimeout(500)
      }
      await delivered.click()
      await dialog.getByText('Status: refunded', { exact: true }).waitFor()
      await signOut()
      console.log('Kafka-backed asynchronous customer notification and order link passed.')
    }
    console.log('Lost checkout response recovery, operator dispatch, delivery, tracking, return and refund passed.')
  }
  assert.deepEqual(errors, [])
  if (assistant === 'live') console.log('Live shopping, cited policy support, order explanation and operations summary passed.')
  if (assistant === 'unavailable') console.log('Assistant fallbacks and independent checkout passed with the provider unavailable.')
  console.log('Storefront browsing, registration, login, persistent cart, checkout, timeout recovery, payment rejection and refund passed.')
} finally {
  await browser?.close()
  await server?.close()
}
