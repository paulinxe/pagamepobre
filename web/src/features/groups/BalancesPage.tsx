import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ChevronLeft, Copy } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { useToast } from '../../components/ui/Toast'
import { getGroupBalances, ApiError, type BalanceEntry } from './api'
import { Button } from '../../components/ui/Button'
import es from '../../locales/es.json'

const t = es.balances

function formatAmountCents(cents: number): string {
  return new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(cents / 100)
}

function amountClass(cents: number): string {
  if (cents > 0) return 'text-accent'
  if (cents < 0) return 'text-destructive'
  return 'text-muted-foreground'
}

function amountLabel(cents: number): string {
  const formatted = formatAmountCents(Math.abs(cents))
  if (cents > 0) return `+${formatted}`
  if (cents < 0) return `−${formatted}`
  return formatted
}

interface PaymentInstruction {
  fromDisplayName: string
  toDisplayName: string
  amountCents: number
}

function computePaymentInstructions(entries: BalanceEntry[]): PaymentInstruction[] {
  const creditors = entries
    .filter(e => e.netBalanceCents > 0)
    .map(e => ({ displayName: e.displayName, balance: e.netBalanceCents }))
    .sort((a, b) => b.balance - a.balance)

  const debtors = entries
    .filter(e => e.netBalanceCents < 0)
    .map(e => ({ displayName: e.displayName, balance: -e.netBalanceCents }))
    .sort((a, b) => b.balance - a.balance)

  const instructions: PaymentInstruction[] = []
  let ci = 0
  let di = 0

  while (ci < creditors.length && di < debtors.length) {
    const payment = Math.min(creditors[ci].balance, debtors[di].balance)
    instructions.push({
      fromDisplayName: debtors[di].displayName,
      toDisplayName: creditors[ci].displayName,
      amountCents: payment,
    })
    creditors[ci].balance -= payment
    debtors[di].balance -= payment
    if (creditors[ci].balance === 0) ci++
    if (debtors[di].balance === 0) di++
  }

  return instructions
}

export function BalancesPage() {
  const { id: groupId } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const { accessToken } = useAuth()

  const [pageState, setPageState] = useState<'loading' | 'loaded' | 'error'>('loading')
  const [entries, setEntries] = useState<BalanceEntry[]>([])
  const [instructions, setInstructions] = useState<PaymentInstruction[]>([])
  const [fetchKey, setFetchKey] = useState(0)

  useEffect(() => {
    if (!groupId || !accessToken) return

    let cancelled = false

    getGroupBalances(accessToken, groupId)
      .then((data) => {
        if (cancelled) return
        setEntries(data.entries)
        setInstructions(computePaymentInstructions(data.entries))
        setPageState('loaded')
      })
      .catch((err: unknown) => {
        if (cancelled) return
        if (err instanceof ApiError && (err.status === 403 || err.status === 404)) {
          navigate(`/groups/${groupId}`, { replace: true })
          return
        }
        setPageState('error')
      })

    return () => { cancelled = true }
  }, [groupId, accessToken, fetchKey, navigate])

  const [copyState, setCopyState] = useState<'idle' | 'copying' | 'error'>('idle')
  const showToast = useToast()

  function handleRetry() {
    setPageState('loading')
    setFetchKey((k) => k + 1)
  }

  function buildSummaryText(): string {
    const lines: string[] = []
    lines.push(`💰 ${t.title}`)
    lines.push('')
    lines.push(`${t.netBalancesSection}:`)
    for (const entry of entries) {
      lines.push(`${entry.displayName}: ${amountLabel(entry.netBalanceCents)}`)
    }
    lines.push('')
    lines.push(`${t.howToSettleSection}:`)
    if (instructions.length === 0) {
      lines.push(t.alreadySettled)
    } else {
      for (const inst of instructions) {
        lines.push(
          `${inst.fromDisplayName} ${t.payFrom} ${formatAmountCents(inst.amountCents)} ${t.payTo} ${inst.toDisplayName}`
        )
      }
    }
    return lines.join('\n')
  }

  async function handleShare() {
    setCopyState('copying')
    try {
      await navigator.clipboard.writeText(buildSummaryText())
      setCopyState('idle')
      showToast(t.shareCopied)
    } catch {
      setCopyState('error')
    }
  }

  return (
    <div className="min-h-screen bg-background flex flex-col items-center">
      {/* Sticky top header */}
      <header className="sticky top-0 w-full max-w-md bg-white border-b border-border z-10 pt-safe">
        <div className="h-16 flex items-center px-4 gap-2">
          <button
            onClick={() => navigate(`/groups/${groupId}`)}
            aria-label={t.back}
            className="p-1 -ml-1 text-foreground"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>
          <h1 className="flex-1 text-center text-base text-lg font-semibold text-foreground pr-6">
            {t.title}
          </h1>
        </div>
      </header>

      {/* Main content */}
      <main className={`flex-1 w-full max-w-md px-4 py-4 ${pageState === 'loaded' && entries.length > 0 ? 'pb-28' : ''}`}>
        {pageState === 'loading' && (
          <ul className="flex flex-col gap-2">
            {[1, 2, 3].map((i) => (
              <li key={i} className="flex items-center justify-between px-4 py-3 bg-card rounded-2xl border border-border">
                <div className="h-4 w-28 bg-muted rounded animate-pulse" />
                <div className="h-4 w-16 bg-muted rounded animate-pulse" />
              </li>
            ))}
          </ul>
        )}

        {pageState === 'error' && (
          <div className="py-8 text-center">
            <p role="alert" className="text-sm text-destructive mb-3">
              {t.loadError}
            </p>
            <Button variant="outline" onClick={handleRetry}>
              {t.retry}
            </Button>
          </div>
        )}

        {pageState === 'loaded' && entries.length === 0 && (
          <p className="text-sm text-muted-foreground text-center py-8">{t.empty}</p>
        )}

        {pageState === 'loaded' && entries.length > 0 && (
          <>
            <p className="text-sm text-muted-foreground text-center mb-4">{t.shareHint}</p>

            {/* Section 1: Net balances */}
            <section aria-label={t.netBalancesSection} className="mb-6">
              <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
                {t.netBalancesSection}
              </h2>
              <ul className="flex flex-col gap-2">
                {entries.map((entry) => (
                  <li
                    key={entry.memberId}
                    className="flex items-center justify-between px-4 py-3 bg-card rounded-2xl border border-border"
                  >
                    <span className="text-sm font-medium text-foreground truncate mr-4">
                      {entry.displayName}
                    </span>
                    <span className={`text-sm font-semibold tabular-nums shrink-0 ${amountClass(entry.netBalanceCents)}`}>
                      {amountLabel(entry.netBalanceCents)}
                    </span>
                  </li>
                ))}
              </ul>
            </section>

            {/* Section 2: Payment instructions — always shown when entries are loaded */}
            <section aria-label={t.howToSettleSection}>
              <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
                {t.howToSettleSection}
              </h2>
              {instructions.length === 0 ? (
                <p className="text-sm text-muted-foreground">{t.alreadySettled}</p>
              ) : (
                <ul className="flex flex-col gap-2">
                  {instructions.map((inst, idx) => (
                    <li
                      key={idx}
                      className="flex items-center gap-1 px-4 py-3 bg-card rounded-2xl border border-border text-sm"
                    >
                      <span className="font-medium text-foreground">{inst.fromDisplayName}</span>
                      <span className="text-muted-foreground">{t.payFrom}</span>
                      <span className="font-semibold tabular-nums text-accent shrink-0">
                        {formatAmountCents(inst.amountCents)}
                      </span>
                      <span className="text-muted-foreground">{t.payTo}</span>
                      <span className="font-medium text-foreground">{inst.toDisplayName}</span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </>
        )}
      </main>

      {pageState === 'loaded' && entries.length > 0 && (
        <div className="fixed bottom-0 inset-x-0 flex justify-center bg-white border-t border-border pb-safe">
          <div className="w-full max-w-md px-4 py-3 flex flex-col gap-2">
            {copyState === 'error' && (
              <div className="flex items-center justify-between gap-2">
                <p className="text-sm text-destructive">{t.shareError}</p>
                <button
                  onClick={handleShare}
                  className="text-sm font-medium text-primary underline-offset-2 hover:underline shrink-0"
                >
                  {t.shareRetry}
                </button>
              </div>
            )}
            <Button
              size="lg"
              className="w-full gap-2"
              onClick={handleShare}
              disabled={copyState === 'copying'}
              aria-label={t.shareAriaLabel}
            >
              <Copy className="w-4 h-4 shrink-0" />
              {t.share}
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
