import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { chromium } from 'playwright-core'
import { preview } from 'vite'

const server = await preview({ preview: { host: '127.0.0.1', port: 4173, strictPort: true } })
let browser
try {
  browser = await chromium.launch({ executablePath: process.env.CHROME_BIN || '/usr/bin/google-chrome' })
  const page = await browser.newPage()
  page.setDefaultTimeout(10000)
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await page.goto('http://127.0.0.1:4173/')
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
      await dialog.getByRole('button', { name: 'Resolve payment successfully' }).click()
      await dialog.getByText('Status: paid', { exact: true }).waitFor()
      await dialog.getByRole('button', { name: 'Simulate cancellation and refund' }).click()
      await dialog.getByText('Status: refunded', { exact: true }).waitFor()
      await dialog.getByRole('button', { name: 'Order history' }).click()
      await dialog.getByText('refunded · ₹31.50', { exact: true }).waitFor()
    }
    await dialog.getByLabel('Close').click()
    await page.getByRole('button', { name: 'Sign out' }).click()
  }
  assert.deepEqual(errors, [])
  console.log('Storefront browsing, registration, login, persistent cart, checkout, timeout recovery and refund passed.')
} finally {
  await browser?.close()
  await server.close()
}
