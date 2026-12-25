import { useId } from 'react'

export function Illustration({ sku }: { sku: string }) {
  const id = useId()
  const ink = 'url(#' + id + ')'
  const mug = sku === 'MUG-01'
  const book = sku === 'BOOK-01'
  return <div className={'art ' + (mug ? 'peach' : book ? 'sage' : 'sky')}>
    <svg viewBox="0 0 320 240" aria-hidden="true">
      <defs>
        <linearGradient id={id}>
          <stop stopColor="#153640" /><stop offset=".28" stopColor="#36616f" />
          <stop offset=".8" stopColor="#112f3a" /><stop offset="1" stopColor="#0a2129" />
        </linearGradient>
      </defs>
      {mug ? <g>
        <ellipse cx="161" cy="189" rx="71" ry="10" fill="#9f6339" opacity=".25" />
        <path d="M201 80 C274 60 256 157 193 148" stroke="#bb4d28" strokeWidth="16" fill="none" />
        <path d="M81 69 L91 169 C94 198 191 198 197 169 L209 69" fill="#db653b" />
        <path d="M97 85 L105 159 Q106 171 124 172" fill="none" stroke="#f48b5c" strokeWidth="9" strokeLinecap="round" />
        <ellipse cx="145" cy="69" rx="64" ry="21" fill="#ffe5c6" />
        <ellipse cx="145" cy="69" rx="55" ry="15" fill="#943c21" />
        <path d="M129 136 L147 118 H164 L146 136 Z" fill="#ffebd4" />
      </g> : book ? <g transform="rotate(-15 160 120)">
        <rect x="100" y="40" width="126" height="172" rx="8" fill="#173c36" />
        <rect x="98" y="37" width="124" height="171" rx="7" fill="#fff5d8" />
        <path d="M188 184v38l8-7 7 7v-38" fill="#e77842" />
        <rect x="93" y="29" width="132" height="171" rx="7" fill="#237260" />
        <path d="M105 29v171M210 29v171" stroke="#15493d" strokeWidth="5" />
        <rect x="124" y="63" width="65" height="34" rx="2" fill="#fff4d8" />
        <path d="M136 76h42m-42 8h31" stroke="#b4ab97" strokeWidth="2" />
      </g> : sku === 'PEN-01' ? <g transform="rotate(46 160 120)">
        <rect x="153" y="14" width="14" height="23" rx="3" fill="#839198" />
        <rect x="148" y="25" width="24" height="163" rx="6" fill={ink} />
        <path d="M148 184h24l-10 34h-4z" fill="#929ba3" />
        <path d="M160 217v7" stroke="#153640" strokeWidth="4" />
        <path d="M153 35h-11v62" fill="none" stroke="#e4aa5a" strokeWidth="6" strokeLinecap="round" />
        <path d="M148 116h24m-24 64h24" stroke="#e4aa5a" strokeWidth="5" />
      </g> : <g stroke="#163943" strokeWidth="4" fill="none">
        <path d="M95 81l65-32 65 32v76l-65 34-65-34zM95 81l65 34 65-34m-65 34v76m-32-126 65 33v30" />
      </g>}
    </svg>
  </div>
}
