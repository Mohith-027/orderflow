import { useEffect, useRef, useState, type FormEvent } from 'react'
import { request } from './api'

type Answer = { answer: string, sources: { id: string, title: string, passage: string }[] }

export function PolicySupport({ token }: { token: string }) {
  const [question, setQuestion] = useState('')
  const [answer, setAnswer] = useState<Answer>()
  const [status, setStatus] = useState<'idle' | 'pending' | 'failed'>('idle')
  const active = useRef<AbortController>(null)
  useEffect(() => () => active.current?.abort(), [])

  async function ask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (status === 'pending' || !question.trim()) return
    const controller = new AbortController()
    active.current = controller
    setStatus('pending')
    setAnswer(undefined)
    try {
      const value = await request<Answer>('me/assistant/support', {
        method: 'POST', headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({ question: question.trim() }),
        signal: controller.signal,
      })
      if (!controller.signal.aborted) {
        setAnswer(value)
        setStatus('idle')
      }
    } catch {
      if (!controller.signal.aborted) setStatus('failed')
    }
  }

  return <section className="grid gap-4 p-7">
    <h2 id="title">Product and return support</h2>
    <form className="grid gap-3" onSubmit={ask}>
      <label>Ask about a policy
        <input required maxLength={300} value={question} onChange={event => setQuestion(event.target.value)} />
      </label>
      <button className="primary" disabled={status === 'pending' || !question.trim()}>Find policy answer</button>
    </form>
    {status === 'pending' && <p role="status">Checking the policy documents…</p>}
    {status === 'failed' && <p role="alert">Policy support is unavailable. You can still view your order activity.</p>}
    {answer && <div aria-live="polite">
      <p>{answer.answer}</p>
      {answer.sources.map(source => <details key={source.id} className="mt-2">
        <summary>Source · {source.title}</summary>
        <p>{source.passage}</p>
      </details>)}
    </div>}
  </section>
}
