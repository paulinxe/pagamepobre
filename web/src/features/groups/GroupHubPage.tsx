import { useEffect, useState } from 'react'
import { useNavigate, useParams, useLocation } from 'react-router-dom'
import { ChevronLeft, Users, Euro } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { getGroup, getPendingMembers, getGroupMembers, ApiError, type GroupResponse } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import { InviteShareActions } from './InviteShareActions'
import { PendingJoinBanner } from './PendingJoinBanner'
import { ExpenseFormSheet } from './ExpenseFormSheet'
import { ExpenseList } from './ExpenseList'
import { GroupVanishedScreen } from './GroupVanishedScreen'
import { Button } from '../../components/ui/Button'
import { useToast } from '../../components/ui/Toast'
import es from '../../locales/es.json'

const t = es.groups.hub

function formatAmountCents(cents: number): string {
  return new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(cents / 100)
}

function formatEndsAt(iso: string): string {
  return new Date(iso).toLocaleDateString('es', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  })
}

function isExpiringSoon(iso: string): boolean {
  const msLeft = new Date(iso).getTime() - Date.now()
  return msLeft > 0 && msLeft < 7 * 24 * 60 * 60 * 1000
}

export function GroupHubPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const location = useLocation()
  const { accessToken } = useAuth()
  const showToast = useToast()

  const stateGroup = (location.state as { group: GroupResponse } | null)?.group ?? null

  const [group, setGroup] = useState<GroupResponse | null>(stateGroup)
  const [loading, setLoading] = useState(!stateGroup)
  const [notFound, setNotFound] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [pendingCount, setPendingCount] = useState<number | null>(null)
  const [memberCount, setMemberCount] = useState<number | null>(null)
  const [expenseListKey, setExpenseListKey] = useState(0)
  const [totalAmountCents, setTotalAmountCents] = useState<number | null>(null)

  useEffect(() => {
    if (stateGroup) return

    let cancelled = false

    getGroup(accessToken!, id!)
      .then((g) => {
        if (!cancelled) setGroup(g)
      })
      .catch((err: unknown) => {
        if (cancelled) return
        if (err instanceof ApiError) {
          if (err.status === 403 || err.status === 404) {
            setNotFound(true)
            return
          }
          setError(resolveApiErrorMessage(err))
        } else {
          setError(t.errorLoading)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })

    return () => { cancelled = true }
  }, [id, accessToken, stateGroup, navigate])

  useEffect(() => {
    if (!group || !accessToken) return

    let cancelled = false

    Promise.allSettled([
      getPendingMembers(accessToken, id!),
      getGroupMembers(accessToken, id!),
    ]).then(([pendingResult, rosterResult]) => {
      if (cancelled) return

      if (pendingResult.status === 'fulfilled') {
        setPendingCount(pendingResult.value.members.length)
      } else {
        setPendingCount(0)
      }

      if (rosterResult.status === 'fulfilled') {
        setMemberCount(rosterResult.value.members.length)
      } else {
        setMemberCount(null)
      }
    })

    return () => { cancelled = true }
  }, [group, id, accessToken])

  if (notFound) {
    return <GroupVanishedScreen />
  }

  if (loading) {
    return (
      <div className="min-h-screen bg-background flex items-center justify-center">
        <p className="text-muted-foreground text-sm">…</p>
      </div>
    )
  }

  if (error) {
    return (
      <div className="min-h-screen bg-background flex items-center justify-center px-4">
        <p className="text-sm text-destructive" role="alert">{error}</p>
      </div>
    )
  }

  if (!group) return null

  return (
    <div className="min-h-screen bg-background flex flex-col items-center">

      {/* Sticky top header */}
      <header className="sticky top-0 w-full max-w-md bg-white border-b border-border z-10 pt-safe">
        <div className="h-16 flex items-center px-4 gap-2">
          <button
            onClick={() => navigate('/')}
            aria-label={t.back}
            className="p-1 -ml-1 text-foreground"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>
          <div className="flex-1 flex flex-col items-center pr-6">
            <h1 className="text-base text-lg font-semibold text-foreground">
              {group.name}
            </h1>
            {group.endsAt && (
              <p className={`text-xs ${isExpiringSoon(group.endsAt) ? 'text-amber-600' : 'text-muted-foreground'}`}>
                {t.endsAt.replace('{date}', formatEndsAt(group.endsAt))}
              </p>
            )}
          </div>
        </div>
      </header>

      {/* Main content */}
      <main className="flex-1 w-full max-w-md px-4 pb-48">

        {pendingCount !== null && pendingCount > 0 && (
          <section className="pt-4">
            <PendingJoinBanner count={pendingCount} groupId={id!} />
          </section>
        )}

        <section aria-label={t.expensesSection} className="py-4 border-b border-border">
          <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
            {t.expensesSection}{totalAmountCents !== null ? ` (${formatAmountCents(totalAmountCents)})` : ''}
          </h2>
          <ExpenseList groupId={id!} refreshKey={expenseListKey} onTotalChange={setTotalAmountCents} />
        </section>

      </main>

      {/* Sticky bottom action bar */}
      <div className="fixed bottom-0 inset-x-0 flex justify-center bg-white border-t border-border pb-safe">
        <div className="w-full max-w-md px-4 pt-3 pb-3 flex flex-col gap-2">

          <div className="flex gap-2">
            <Button
              variant="outline"
              size="lg"
              className="flex-1 gap-2 justify-start px-4"
              onClick={() => navigate(`/groups/${id}/balances`)}
            >
              <Euro className="w-4 h-4 shrink-0" />
              {es.balances.balancesButton}
            </Button>
            <ExpenseFormSheet
              groupId={id!}
              onCreated={() => {
                setExpenseListKey(k => k + 1)
                showToast(es.expense.success)
              }}
            />
          </div>

          <section aria-label={t.inviteSection}>
            <InviteShareActions groupId={id!} />
          </section>

          <Button
            variant="outline"
            size="lg"
            className="w-full gap-2 justify-between px-4"
            onClick={() => navigate(`/groups/${id}/members`)}
          >
            <span className="flex items-center gap-2">
              <Users className="w-4 h-4 shrink-0" />
              {es.groups.viewMembers.replace('{count}', memberCount !== null ? String(memberCount) : '…')}
            </span>
          </Button>

        </div>
      </div>

    </div>
  )
}
