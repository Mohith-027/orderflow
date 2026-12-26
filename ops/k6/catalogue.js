import http from 'k6/http'
import { check, sleep } from 'k6'

const origin = __ENV.ORDERFLOW_BASE_URL || 'http://127.0.0.1:8080'

export const options = {
  vus: 5,
  duration: '20s',
  thresholds: {
    checks: ['rate==1'],
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<1000'],
  },
}

export default function () {
  const catalogue = http.get(`${origin}/api/v1/products?q=PEN-01`)
  check(catalogue, { 'catalogue succeeds': response => response.status === 200 })

  const quote = http.post(`${origin}/api/v1/quotes`, JSON.stringify({
    items: [{ sku: 'PEN-01', quantity: 2 }],
  }), { headers: { 'Content-Type': 'application/json' } })
  check(quote, {
    'quote returns the current seed price': response =>
      response.status === 200 && response.json('subtotalPaise') === 3150,
  })
  sleep(0.5)
}
