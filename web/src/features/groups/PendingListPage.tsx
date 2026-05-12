import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ChevronLeft } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { useToast } from '../../components/ui/Toast'
import { Button } from '../../components/ui/Button'
import {
  getPendingMembers,
  approveMember,
  declineMember,
  ApiError,
  type PendingMember,
} from './api'
import { formatDate } from '../../lib/date'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.pending

type PageState = 'loading' | 'loaded' | 'error'

type RowAction = { memberId: string; action: 'approve' | 'decline' }

interface PendingListState {
  pageState: PageState
  members: PendingMember[]
  rowError: Record<string, string>
  pendingAction: RowAction | null
}

export function PendingListPage() {
  const { id: groupId } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const { accessToken } = useAuth()
  const showToast = useToast()

  const [state, setState] = useState<PendingListState>({
    pageState: 'loading',
    members: [],
    rowError: {},
    pendingAction: null,
  })

  function loadPending() {
    setState((prev) => ({ ...prev, pageState: 'loading', rowError: {} }))
    getPendingMembers(accessToken!, groupId!)
      .then((data) => {
        setState({
          pageState: 'loaded',
          members: data.members,
          rowError: {},
          pendingAction: null,
        })
      })
      .catch((err: unknown) => {
        if (err instanceof ApiError && (err.status === 403 || err.status === 404)) {
          navigate(`/groups/${groupId}`, { replace: true })
          return
        }
        setState((prev) => ({
          ...prev,
          pageState: 'error',
          rowError: {},
          pendingAction: null,
        }))
      })
  }

  useEffect(() => {
    loadPending()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [groupId, accessToken])

  function handleApprove(memberId: string) {
    setState((prev) => ({
      ...prev,
      pendingAction: { memberId, action: 'approve' },
      rowError: { ...prev.rowError, [memberId]: '' },
    }))

    approveMember(accessToken!, groupId!, memberId)
      .then(() => {
        setState((prev) => ({
          ...prev,
          members: prev.members.filter((m) => m.id !== memberId),
          pendingAction: null,
        }))
        showToast(t.approveSuccess)
      })
      .catch((err: unknown) => {
        const message =
          err instanceof ApiError ? resolveApiErrorMessage(err) : t.actionError
        setState((prev) => ({
          ...prev,
          rowError: { ...prev.rowError, [memberId]: message },
          pendingAction: null,
        }))
      })
  }

  function handleDecline(memberId: string) {
    setState((prev) => ({
      ...prev,
      pendingAction: { memberId, action: 'decline' },
      rowError: { ...prev.rowError, [memberId]: '' },
    }))

    declineMember(accessToken!, groupId!, memberId)
      .then(() => {
        setState((prev) => ({
          ...prev,
          members: prev.members.filter((m) => m.id !== memberId),
          pendingAction: null,
        }))
        showToast(t.declineSuccess)
      })
      .catch((err: unknown) => {
        const message =
          err instanceof ApiError ? resolveApiErrorMessage(err) : t.actionError
        setState((prev) => ({
          ...prev,
          rowError: { ...prev.rowError, [memberId]: message },
          pendingAction: null,
        }))
      })
  }

  return (
    <div className="min-h-screen bg-background flex flex-col items-center">
      {/* Sticky top header */}
      <header className="sticky top-0 w-full max-w-md bg-white border-b border-border z-10 pt-safe">
        <div className="h-16 flex items-center px-4 gap-2">
          <button
            onClick={() => navigate(-1)}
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
      <main className="flex-1 w-full max-w-md px-4 py-4">
        {state.pageState === 'loading' && (
          <ul className="animate-pulse space-y-4">
            {[1, 2, 3].map((i) => (
              <li
                key={i}
                className="flex items-center justify-between gap-4 py-3 border-b border-border"
              >
                <div className="space-y-2">
                  <div className="h-4 w-32 bg-muted rounded" />
                  <div className="h-3 w-24 bg-muted rounded" />
                </div>
                <div className="flex gap-2">
                  <div className="h-9 w-20 bg-muted rounded-xl" />
                  <div className="h-9 w-20 bg-muted rounded-xl" />
                </div>
              </li>
            ))}
          </ul>
        )}

        {state.pageState === 'error' && (
          <div className="py-8 text-center">
            <p className="text-sm text-destructive mb-3" role="alert">
              {t.loadError}
            </p>
            <Button variant="outline" onClick={loadPending}>
              {t.retry}
            </Button>
          </div>
        )}

        {state.pageState === 'loaded' && state.members.length === 0 && (
          <p className="text-sm text-muted-foreground text-center py-8">
            {t.empty}
          </p>
        )}

        {state.pageState === 'loaded' && state.members.length > 0 && (
          <ul>
            {state.members.map((member) => {
              const isBusy = state.pendingAction?.memberId === member.id
              return (
                <li
                  key={member.id}
                  className="flex items-center justify-between gap-4 py-3 border-b border-border"
                >
                  <div className="min-w-0">
                    <p className="font-medium text-foreground truncate">
                      {member.displayName}
                    </p>
                    <p className="text-sm text-muted-foreground">
                      {t.requestedAt.replace(
                        '{date}',
                        formatDate(member.requestedAt),
                      )}
                    </p>
                    {state.rowError[member.id] && (
                      <p
                        className="text-sm text-red-600 mt-1"
                        role="alert"
                      >
                        {state.rowError[member.id]}
                      </p>
                    )}
                  </div>
                  <div className="flex gap-2 shrink-0">
                    <Button
                      variant="default"
                      size="sm"
                      disabled={isBusy}
                      onClick={() => handleApprove(member.id)}
                    >
                      {isBusy &&
                      state.pendingAction?.action === 'approve'
                        ? '…'
                        : t.approve}
                    </Button>
                    <Button
                      variant="secondary"
                      size="sm"
                      disabled={isBusy}
                      onClick={() => handleDecline(member.id)}
                    >
                      {isBusy &&
                      state.pendingAction?.action === 'decline'
                        ? '…'
                        : t.decline}
                    </Button>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </main>
    </div>
  )
}
