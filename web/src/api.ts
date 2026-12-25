export type Product = {
  sku: string
  name: string
  category: string
  unitPricePaise: number
  version: number
}
export type Results = { items: Product[], total: number, size: number, page: number }
export type Session = { email: string, role: 'CUSTOMER' | 'ADMIN', token: string, expiresAt: number }

export class ApiError extends Error {
  constructor(readonly status: number) {
    super('Request failed with status ' + status)
  }
}

export async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const response = await fetch('/api/v1/' + path, { ...options, credentials: 'omit' })
  if (!response.ok) throw new ApiError(response.status)
  return response.json()
}

export async function authenticate(email: string, password: string, register: boolean): Promise<Session> {
  const input = {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: email.trim(), password }),
  }
  if (register) await request('accounts', input)
  const { accessToken, expiresIn } = await request<{ accessToken: string, expiresIn: number }>('auth/login', input)
  const me = await request<Pick<Session, 'role' | 'email'>>('me', {
    headers: { Authorization: 'Bearer ' + accessToken },
  })
  return { ...me, token: accessToken, expiresAt: Date.now() + expiresIn * 1000 }
}

const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' })
export const price = (paise: number) => inr.format(paise / 100)
