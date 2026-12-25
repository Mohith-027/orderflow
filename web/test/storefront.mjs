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
      await dialog.getByLabel('Remove Ballpoint pen').click()
      await dialog.getByText('Your cart is empty.').waitFor()
    }
    await dialog.getByLabel('Close').click()
    await page.getByRole('button', { name: 'Sign out' }).click()
  }
  assert.deepEqual(errors, [])
  console.log('Storefront browsing, registration, login and persistent cart passed.')
} finally {
  await browser?.close()
  await server.close()
}
