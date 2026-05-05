import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { Plus, Share2 } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { AppShell } from '../../app/AppShell'
import { Button } from '../../components/ui/Button'
import { getGroups, ApiError, type GroupResponse } from './api'
import { EmptyHome } from './EmptyHome'
import { GroupList } from './GroupList'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.home

function CreateGroupFooter() {
  const navigate = useNavigate()
  return (
    <footer className="w-full max-w-md px-4 pt-4 pb-[max(1rem,env(safe-area-inset-bottom))] flex flex-row gap-3">
      <Button
        className="flex-1 min-w-0"
        size="lg"
        variant="outline"
        onClick={() => navigate('/groups/join')}
      >
        <Share2 className="w-5 h-5" />
        {t.joinAnotherGroupShort}
      </Button>
      <Button
        className="flex-1 min-w-0"
        size="lg"
        onClick={() => navigate('/groups/new')}
      >
        <Plus className="w-5 h-5" />
        {t.createGroup}
      </Button>
    </footer>
  )
}

export function HomePage() {
  const { accessToken } = useAuth()
  const location = useLocation()
  const navError = (location.state as { error: string } | null)?.error ?? null

  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [groups, setGroups] = useState<GroupResponse[]>([])
  const [retryCount, setRetryCount] = useState(0)

  useEffect(() => {
    let cancelled = false

    getGroups(accessToken!)
      .then((result) => {
        if (!cancelled) {
          setGroups(result)
          setLoading(false)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          if (err instanceof ApiError) {
            setError(resolveApiErrorMessage(err))
          } else {
            setError(t.errorRetry)
          }
          setLoading(false)
        }
      })

    return () => { cancelled = true }
  }, [accessToken, retryCount])

  function handleRetry() {
    setLoading(true)
    setError(null)
    setGroups([])
    setRetryCount((c) => c + 1)
  }

  const errorBanner = navError ? (
    <p className="text-sm text-destructive mb-4" role="alert">{navError}</p>
  ) : null

  if (loading) {
    return (
      <AppShell bottomSlot={null}>
        {errorBanner}
        <EmptyHome state="loading" error={null} onRetry={handleRetry} />
      </AppShell>
    )
  }

  if (error) {
    return (
      <AppShell bottomSlot={null}>
        {errorBanner}
        <EmptyHome state="error" error={error} onRetry={handleRetry} />
      </AppShell>
    )
  }

  if (groups.length === 0) {
    return (
      <AppShell bottomSlot={null}>
        {errorBanner}
        <EmptyHome state="empty" error={null} onRetry={handleRetry} />
      </AppShell>
    )
  }

  return (
    <AppShell bottomSlot={<CreateGroupFooter />}>
      {errorBanner}
      <GroupList groups={groups} />
    </AppShell>
  )
}
