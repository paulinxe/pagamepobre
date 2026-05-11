import { useEffect, useState, useCallback } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ChevronLeft } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { useToast } from '../../components/ui/Toast'
import { getGroupMembers, addGhostMember, ApiError, type RosterMember } from './api'
import { Button } from '../../components/ui/Button'
import { Input } from '../../components/ui/Input'
import { Label } from '../../components/ui/Label'
import {
  Sheet,
  SheetContent,
  SheetTitle,
  SheetClose,
} from '../../components/ui/Sheet'
import { timeAgo, avatarStyle } from '../../lib/date'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.roster

type PageState = 'loading' | 'loaded' | 'error'

interface RosterPageState {
  pageState: PageState
  members: RosterMember[]
}

function Avatar({ name, ghost }: { name: string; ghost?: boolean }) {
  const initial = name.charAt(0).toUpperCase()
  const style = avatarStyle(name)
  return (
    <div
      className={`w-10 h-10 rounded-full flex items-center justify-center text-sm font-semibold shrink-0 ${ghost ? 'bg-muted text-muted-foreground' : ''}`}
      style={ghost ? undefined : { backgroundColor: style.bg, color: style.text }}
      aria-hidden="true"
    >
      {initial}
    </div>
  )
}

function AddMemberSheet({
  groupId,
  open,
  onOpenChange,
  onAdded,
}: {
  groupId: string
  open: boolean
  onOpenChange: (open: boolean) => void
  onAdded: () => void
}) {
  const { accessToken } = useAuth()
  const showToast = useToast()
  const [displayName, setDisplayName] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [fieldError, setFieldError] = useState<string | null>(null)

  const reset = useCallback(() => {
    setDisplayName('')
    setFieldError(null)
    setSubmitting(false)
  }, [])

  useEffect(() => {
    if (open) reset()
  }, [open, reset])

  async function handleSubmit(e: React.SyntheticEvent) {
    e.preventDefault()
    const trimmed = displayName.trim()
    if (trimmed.length < 2 || trimmed.length > 50) {
      setFieldError(es.join.displayNameError)
      return
    }
    if (!accessToken) return
    setFieldError(null)
    setSubmitting(true)
    try {
      await addGhostMember(accessToken, groupId, trimmed)
      showToast(t.addMemberSuccess)
      onOpenChange(false)
      onAdded()
    } catch (err) {
      if (err instanceof ApiError) {
        setFieldError(resolveApiErrorMessage(err))
      } else {
        setFieldError(t.addMemberError)
      }
      setSubmitting(false)
    }
  }

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent className="flex flex-col max-h-[90dvh] overflow-hidden">
        <div className="flex items-center justify-between mb-4">
          <SheetTitle className="text-lg font-semibold">{t.addMemberTitle}</SheetTitle>
          <SheetClose asChild>
            <button
              type="button"
              className="text-sm text-muted-foreground hover:text-foreground"
              aria-label={t.back}
            >
              {t.back}
            </button>
          </SheetClose>
        </div>
        <div className="flex-1 overflow-y-auto space-y-5 pr-1 pl-1 pb-1">
          <p className="text-sm text-muted-foreground">{t.addMemberHint}</p>
          <div>
            <Label htmlFor="ghost-name" className="mb-2">{es.join.displayNameLabel}</Label>
            <Input
              id="ghost-name"
              value={displayName}
              onChange={(e) => { setDisplayName(e.target.value); setFieldError(null) }}
              onKeyDown={(e) => { if (e.key === 'Enter') handleSubmit(e) }}
              placeholder={es.join.displayNamePlaceholder}
              autoComplete="off"
              maxLength={50}
              aria-invalid={fieldError ? 'true' : 'false'}
              aria-describedby={fieldError ? 'ghost-name-error' : undefined}
              disabled={submitting}
            />
            {fieldError && (
              <p id="ghost-name-error" className="text-sm text-destructive mt-1" role="alert">
                {fieldError}
              </p>
            )}
          </div>
        </div>

        {/* Sticky footer */}
        <div className="sticky bottom-0 bg-card pt-3 pb-2 -mx-6 px-6 border-t border-border mt-2">
          <Button
            type="button"
            className="w-full"
            disabled={submitting}
            onClick={handleSubmit}
          >
            {submitting ? '…' : t.addMemberSubmit}
          </Button>
        </div>
      </SheetContent>
    </Sheet>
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
  const [addSheetOpen, setAddSheetOpen] = useState(false)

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
          <h1 className="flex-1 text-center text-base text-lg font-semibold text-foreground">
            {t.title}
          </h1>
        </div>
      </header>

      {/* Main content */}
      <main className={`flex-1 w-full max-w-md px-4 py-4 ${state.pageState === 'loaded' ? 'pb-20' : ''}`}>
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
                    <Avatar name={member.displayName} ghost={member.userId === null} />
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-2">
                        <p className="font-medium text-foreground truncate">
                          {member.displayName}
                        </p>
                        {member.userId === null && (
                          <span className="inline-flex items-center rounded-full bg-muted px-2 py-0.5 text-[10px] font-medium text-muted-foreground">
                            {t.ghostBadge}
                          </span>
                        )}
                      </div>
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

      {state.pageState === 'loaded' && (
        <div className="fixed bottom-0 inset-x-0 flex justify-center bg-white border-t border-border pb-safe z-10">
          <div className="w-full max-w-md px-4 py-3">
            <Button
              size="lg"
              className="w-full gap-2"
              onClick={() => setAddSheetOpen(true)}
            >
              <svg
                xmlns="http://www.w3.org/2000/svg"
                width="16"
                height="16"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
                className="w-4 h-4 shrink-0"
              >
                <path d="M5 12h14" />
                <path d="M12 5v14" />
              </svg>
              {t.addMember}
            </Button>
          </div>
        </div>
      )}

      <AddMemberSheet
        groupId={groupId!}
        open={addSheetOpen}
        onOpenChange={setAddSheetOpen}
        onAdded={() => setFetchKey((k) => k + 1)}
      />
    </div>
  )
}
