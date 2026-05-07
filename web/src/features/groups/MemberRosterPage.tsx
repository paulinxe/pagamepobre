import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ChevronLeft } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { getGroupMembers, ApiError, type RosterMember } from './api'
import { Button } from '../../components/ui/Button'
import { timeAgo, avatarStyle } from '../../lib/date'
import es from '../../locales/es.json'

const t = es.roster

type PageState = 'loading' | 'loaded' | 'error'

interface RosterPageState {
  pageState: PageState
  members: RosterMember[]
}

function Avatar({ name }: { name: string }) {
  const initial = name.charAt(0).toUpperCase()
  const style = avatarStyle(name)
  return (
    <div
      className="w-10 h-10 rounded-full flex items-center justify-center text-sm font-semibold shrink-0"
      style={{ backgroundColor: style.bg, color: style.text }}
      aria-hidden="true"
    >
      {initial}
    </div>
  )
}

export function MemberRosterPage() {
  const { id: groupId } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const { accessToken } = useAuth()

  const [state, setState] = useState<RosterPageState>({
    pageState: 'loading',
    members: [],
  })
  const [fetchKey, setFetchKey] = useState(0)

  useEffect(() => {
    if (!groupId || !accessToken) return

    let cancelled = false

    getGroupMembers(accessToken, groupId)
      .then((data) => {
        if (cancelled) return
        setState({
          pageState: 'loaded',
          members: data.members,
        })
      })
      .catch((err: unknown) => {
        if (cancelled) return
        if (err instanceof ApiError && (err.status === 403 || err.status === 404)) {
          navigate(`/groups/${groupId}`, { replace: true })
          return
        }
        setState({ pageState: 'error', members: [] })
      })

    return () => { cancelled = true }
  }, [groupId, accessToken, fetchKey, navigate])

  function handleRetry() {
    setState({ pageState: 'loading', members: [] })
    setFetchKey((k) => k + 1)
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
      <main className="flex-1 w-full max-w-md px-4 py-4">
        {state.pageState === 'loading' && (
          <>
            <div className="h-4 w-20 bg-muted rounded animate-pulse mb-3" />
            <ul className="flex flex-col gap-2">
              {[1, 2, 3].map((i) => (
                <li key={i} className="bg-card rounded-2xl border border-border overflow-hidden">
                  <div className="flex items-center gap-3 px-4 py-3">
                    <div className="w-10 h-10 rounded-full bg-muted animate-pulse shrink-0" />
                    <div className="space-y-2 flex-1">
                      <div className="h-4 w-32 bg-muted rounded animate-pulse" />
                      <div className="h-3 w-24 bg-muted rounded animate-pulse" />
                    </div>
                  </div>
                </li>
              ))}
            </ul>
          </>
        )}

        {state.pageState === 'error' && (
          <div className="py-8 text-center">
            <p className="text-sm text-destructive mb-3" role="alert">
              {t.loadError}
            </p>
            <Button variant="outline" onClick={handleRetry}>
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
          <>
            <p className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
              {state.members.length} {t.membersLabel}
            </p>
            <ul className="flex flex-col gap-2">
              {state.members.map((member) => (
                <li
                  key={member.id}
                  className="bg-card rounded-2xl border border-border overflow-hidden"
                >
                  <div className="flex items-center gap-3 px-4 py-3">
                    <Avatar name={member.displayName} />
                    <div className="min-w-0">
                      <p className="font-medium text-foreground truncate">
                        {member.displayName}
                      </p>
                      <p className="text-sm text-muted-foreground">
                        {timeAgo(member.joinedAt)}
                      </p>
                    </div>
                  </div>
                </li>
              ))}
            </ul>
          </>
        )}
      </main>
    </div>
  )
}
