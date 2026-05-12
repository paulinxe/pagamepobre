import { useState, useEffect, useRef } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { ArrowLeft, Clock, CheckCircle, AlertCircle, Hash } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { AppShell } from '../../app/AppShell'
import { Button } from '../../components/ui/Button'
import { Input } from '../../components/ui/Input'
import { Label } from '../../components/ui/Label'
import { Skeleton } from '../../components/ui/Skeleton'
import { getInvitePreview, postJoin, postClaimGhostMember, ApiError } from './api'
import { useToast } from '../../components/ui/Toast'
import es from '../../locales/es.json'

const t = es.join

type JoinState =
  | 'loading'
  | 'form'
  | 'submitting'
  | 'pending'
  | 'approved'
  | 'alreadyMember'
  | 'invalidLink'

interface StateData {
  groupName: string
  groupId: string
  displayName: string
  fieldError: string | null
  unlinkedMembers: Array<{ id: string; displayName: string }>
  selectedGhostId: string | null
  showManualForm: boolean
}

function GroupBadge({ name }: { name: string }) {
  return (
    <div className="flex items-center gap-3 bg-muted/60 rounded-xl px-4 py-3 w-full max-w-xs">
      <div className="flex items-center justify-center w-8 h-8 rounded-full bg-muted text-muted-foreground shrink-0">
        <Hash className="w-4 h-4" />
      </div>
      <div className="flex flex-col min-w-0 text-left">
        <span className="text-[10px] font-semibold uppercase tracking-widest text-muted-foreground">
          Grupo
        </span>
        <span className="text-sm font-semibold text-foreground truncate">{name}</span>
      </div>
    </div>
  )
}

export function JoinPage() {
  const { token } = useParams<{ token: string }>()
  const navigate = useNavigate()
  const { accessToken } = useAuth()
  const displayNameRef = useRef<HTMLInputElement>(null)

  const showToast = useToast()

  const [joinState, setJoinState] = useState<JoinState>('loading')
  const [data, setData] = useState<StateData>({
    groupName: '',
    groupId: '',
    displayName: '',
    fieldError: null,
    unlinkedMembers: [],
    selectedGhostId: null,
    showManualForm: false,
  })

  useEffect(() => {
    if (!token) {
      setJoinState('invalidLink')
      return
    }

    getInvitePreview(token, accessToken!)
      .then(({ groupId, groupName, unlinkedMembers }) => {
        setData(d => ({ ...d, groupId, groupName, unlinkedMembers }))
        setJoinState('form')
      })
      .catch(() => {
        setJoinState('invalidLink')
      })
  }, [token, accessToken])

  function handleClaim() {
    if (data.selectedGhostId === null) return
    setData(d => ({ ...d, fieldError: null }))
    setJoinState('submitting')

    postClaimGhostMember(token!, data.selectedGhostId, accessToken!)
      .then(() => {
        setJoinState('approved')
      })
      .catch((err: unknown) => {
        if (err instanceof ApiError) {
          if (err.code === 'GHOST_MEMBER_ALREADY_CLAIMED') {
            showToast(t.claimError)
            setData(d => ({ ...d, selectedGhostId: null, fieldError: null }))
            setJoinState('form')
            return
          }
          if (err.status === 404) {
            setJoinState('invalidLink')
            return
          }
        }
        setData(d => ({ ...d, fieldError: t.claimError }))
        setJoinState('form')
      })
  }

  function handleJoin() {
    const trimmed = data.displayName.trim()

    if (trimmed.length < 2 || trimmed.length > 50) {
      setData(d => ({ ...d, fieldError: t.displayNameError }))
      displayNameRef.current?.focus()
      return
    }

    setData(d => ({ ...d, fieldError: null }))
    setJoinState('submitting')

    postJoin(token!, trimmed, accessToken!)
      .then(() => {
        setJoinState('pending')
      })
      .catch((err: unknown) => {
        if (err instanceof ApiError) {
          if (err.code === 'ALREADY_MEMBER') {
            setJoinState('alreadyMember')
            return
          }
          if (err.code === 'DISPLAY_NAME_TAKEN') {
            setData(d => ({ ...d, fieldError: t.displayNameTaken }))
            setJoinState('form')
            setTimeout(() => displayNameRef.current?.focus(), 0)
            return
          }
          if (err.code === 'VALIDATION_ERROR' && err.status === 400) {
            setData(d => ({ ...d, fieldError: t.displayNameError }))
            setJoinState('form')
            setTimeout(() => displayNameRef.current?.focus(), 0)
            return
          }
          if (err.status === 404) {
            setJoinState('invalidLink')
            return
          }
        }
        setData(d => ({ ...d, fieldError: 'No se pudo enviar la solicitud. Inténtalo de nuevo.' }))
        setJoinState('form')
      })
  }

  if (joinState === 'loading') {
    return (
      <AppShell>
        <div className="py-6">
          <Skeleton className="h-8 w-40 mb-6" />
          <div className="bg-card rounded-2xl p-6 shadow-sm border border-border space-y-4">
            <Skeleton className="h-6 w-48" />
            <Skeleton className="h-10 w-full" />
            <Skeleton className="h-10 w-full" />
            <Skeleton className="h-14 w-full rounded-xl" />
          </div>
        </div>
      </AppShell>
    )
  }

  if (joinState === 'invalidLink') {
    return (
      <AppShell bottomSlot={
        <div className="w-full max-w-md px-4 py-3">
          <Button variant="outline" className="w-full h-12 rounded-xl bg-white" onClick={() => navigate('/')}>
            <ArrowLeft className="w-4 h-4" /> {t.goHome}
          </Button>
        </div>
      }>
        <div className="pt-10 flex flex-col items-center gap-4 text-center">
          <div className="flex items-center justify-center w-14 h-14 rounded-full bg-destructive/10">
            <AlertCircle className="w-7 h-7 text-destructive" />
          </div>
          <p className="text-base font-semibold text-foreground">{t.invalidLink}</p>
        </div>
      </AppShell>
    )
  }

  if (joinState === 'pending') {
    return (
      <AppShell bottomSlot={
        <div className="w-full max-w-md px-4 py-3">
          <Button variant="outline" className="w-full h-12 rounded-xl bg-white" onClick={() => navigate('/')}>
            <ArrowLeft className="w-4 h-4" /> {t.goHome}
          </Button>
        </div>
      }>
        <div className="pt-10 flex flex-col items-center gap-6 text-center">
          <div className="flex flex-col items-center gap-3">
            <div className="flex items-center justify-center w-14 h-14 rounded-full bg-[oklch(0.5_0.15_145)]/10">
              <Clock className="w-7 h-7 text-[oklch(0.5_0.15_145)]" />
            </div>
            <h2 className="text-xl font-bold text-foreground">{t.pendingTitle}</h2>
            <p className="text-sm text-muted-foreground">{t.pendingMessage}</p>
          </div>
          {data.groupName && <GroupBadge name={data.groupName} />}
        </div>
      </AppShell>
    )
  }

  if (joinState === 'alreadyMember') {
    return (
      <AppShell bottomSlot={
        <div className="w-full max-w-md px-4 py-3">
          <Button className="w-full h-12 rounded-xl" onClick={() => navigate(`/groups/${data.groupId}`)}>
            {t.goToGroup}
          </Button>
        </div>
      }>
        <div className="pt-10 flex flex-col items-center gap-6 text-center">
          <div className="flex flex-col items-center gap-3">
            <div className="flex items-center justify-center w-14 h-14 rounded-full bg-primary/10">
              <CheckCircle className="w-7 h-7 text-primary" />
            </div>
            <p className="text-base font-semibold text-foreground">{t.alreadyMember}</p>
          </div>
          {data.groupName && <GroupBadge name={data.groupName} />}
        </div>
      </AppShell>
    )
  }

  if (joinState === 'approved') {
    return (
      <AppShell bottomSlot={
        <div className="w-full max-w-md px-4 py-3">
          <Button className="w-full h-12 rounded-xl" onClick={() => navigate(`/groups/${data.groupId}`)}>
            {t.goToGroup}
          </Button>
        </div>
      }>
        <div className="pt-10 flex flex-col items-center gap-6 text-center">
          <CheckCircle className="w-7 h-7 text-primary" />
          <p className="text-base font-semibold text-foreground">{t.claimSuccess}</p>
          {data.groupName && <GroupBadge name={data.groupName} />}
        </div>
      </AppShell>
    )
  }

  const isSubmitting = joinState === 'submitting'
  const joiningTitle = t.joiningTitle.replace('{groupName}', data.groupName)

  return (
    <AppShell>
      <main className="py-6">
        <header className="grid grid-cols-[1fr_auto_1fr] items-center mb-6">
          <button
            type="button"
            onClick={() => navigate('/')}
            disabled={isSubmitting}
            className="text-sm text-muted-foreground hover:text-foreground flex items-center gap-1 justify-start disabled:opacity-60"
          >
            <ArrowLeft className="w-4 h-4" /> {t.back}
          </button>
          <div />
        </header>

        <div className="bg-card rounded-2xl p-6 shadow-sm border border-border">
          <h2 className="text-xl font-bold text-foreground mb-6">{joiningTitle}</h2>

          <div className="space-y-5">
            {/* Ghost claim section */}
            {data.unlinkedMembers.length > 0 && (
              <div>
                <p className="text-sm font-semibold text-foreground mb-2">{t.claimTitle}</p>
                <p className="text-xs text-muted-foreground mb-3">{t.claimHint}</p>
                <div className="flex flex-wrap gap-2 mb-4">
                  {data.unlinkedMembers.map((m) => (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => setData(d => ({
                        ...d,
                        selectedGhostId: d.selectedGhostId === m.id ? null : m.id,
                        showManualForm: false,
                      }))}
                      className={`px-3 py-1.5 rounded-full text-sm border transition-colors ${
                        data.selectedGhostId === m.id
                          ? 'bg-primary text-primary-foreground border-primary'
                          : 'bg-background border-border text-foreground'
                      }`}
                    >
                      {m.displayName}
                    </button>
                  ))}
                </div>

                {/* Claim button */}
                {data.selectedGhostId !== null && (
                  <div className="pt-2">
                    <Button
                      type="button"
                      disabled={isSubmitting}
                      className="w-full h-11 text-base rounded-xl"
                      onClick={handleClaim}
                    >
                      {isSubmitting
                        ? '…'
                        : t.claimButton.replace(
                            '{name}',
                            data.unlinkedMembers.find((m) => m.id === data.selectedGhostId)?.displayName ?? ''
                          )}
                    </Button>
                  </div>
                )}

                {/* Toggle manual form */}
                <button
                  type="button"
                  onClick={() => setData(d => ({
                    ...d,
                    showManualForm: !d.showManualForm,
                    selectedGhostId: null,
                    fieldError: null,
                  }))}
                  className="w-full flex items-center gap-3 text-xs text-muted-foreground mt-4"
                >
                  <span className="h-px flex-1 bg-border" />
                  {data.showManualForm ? t.collapse : t.notInList}
                  <span className="h-px flex-1 bg-border" />
                </button>
              </div>
            )}

            {/* Manual join section */}
            {(data.unlinkedMembers.length === 0 || data.showManualForm) && (
              <div className="space-y-5">
                <div>
                  <Label htmlFor="display-name" className="mb-2">{t.displayNameLabel}</Label>
                  <Input
                    id="display-name"
                    ref={displayNameRef}
                    value={data.displayName}
                    onChange={(e) => setData(d => ({ ...d, displayName: e.target.value, fieldError: null }))}
                    placeholder={t.displayNamePlaceholder}
                    autoComplete="off"
                    maxLength={50}
                    aria-invalid={data.fieldError ? true : undefined}
                    aria-describedby={data.fieldError ? 'display-name-error' : undefined}
                    disabled={isSubmitting}
                  />
                  {data.fieldError && (
                    <p
                      id="display-name-error"
                      className="text-sm text-destructive mt-1"
                      role="alert"
                      aria-live="polite"
                    >
                      {data.fieldError}
                    </p>
                  )}
                </div>

                <div className="pt-2">
                  <Button
                    type="button"
                    disabled={isSubmitting}
                    className="w-full h-12 text-base rounded-xl"
                    onClick={handleJoin}
                  >
                    {isSubmitting ? '…' : t.submitButton}
                  </Button>
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Approval hint — only for manual join */}
        {(data.unlinkedMembers.length === 0 || data.showManualForm) && (
          <p className="text-sm text-muted-foreground text-center mt-6 px-2">
            Alguien del grupo deberá aprobar tu solicitud para que puedas acceder.
          </p>
        )}
      </main>
    </AppShell>
  )
}
