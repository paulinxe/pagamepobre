import { useEffect, useState } from 'react'
import { useNavigate, useParams, useLocation } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { AppShell } from '../../app/AppShell'
import { getGroup, ApiError, type GroupResponse } from './api'
import es from '../../locales/es.json'

const t = es.groups.hub

export function GroupHubPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const location = useLocation()
  const { accessToken } = useAuth()

  const stateGroup = (location.state as { group: GroupResponse } | null)?.group ?? null

  const [group, setGroup] = useState<GroupResponse | null>(stateGroup)
  const [loading, setLoading] = useState(!stateGroup)
  const [error, setError] = useState<string | null>(null)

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
            navigate('/', { replace: true, state: { error: t.notFound } })
            return
          }
          setError(err.message || t.errorLoading)
        } else {
          setError(t.errorLoading)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })

    return () => { cancelled = true }
  }, [id, accessToken, stateGroup, navigate])

  if (loading) {
    return (
      <AppShell>
        <main className="py-8 flex items-center justify-center">
          <p className="text-muted-foreground text-sm">…</p>
        </main>
      </AppShell>
    )
  }

  if (error) {
    return (
      <AppShell>
        <main className="py-8">
          <p className="text-sm text-destructive" role="alert">{error}</p>
        </main>
      </AppShell>
    )
  }

  if (!group) {
    return null
  }

  return (
    <AppShell>
      <main>
        <header className="pt-4 pb-3">
          <button
            onClick={() => navigate('/')}
            className="text-sm text-primary hover:underline mb-2 flex items-center gap-1"
          >
            <ArrowLeft className="w-4 h-4" /> {t.back}
          </button>
          <h1 className="text-xl font-bold text-foreground">{group.name}</h1>
        </header>

        <section aria-label={t.inviteSection} className="py-4 border-t border-border">
          <h2 className="text-base font-semibold text-foreground">{t.inviteSection}</h2>
          <p className="text-sm text-muted-foreground mt-1">{t.comingSoon}</p>
        </section>

        <section aria-label={t.membersSection} className="py-4 border-t border-border">
          <h2 className="text-base font-semibold text-foreground">{t.membersSection}</h2>
          <p className="text-sm text-muted-foreground mt-1">{t.comingSoon}</p>
        </section>

        <section aria-label={t.expensesSection} className="py-4 border-t border-border">
          <h2 className="text-base font-semibold text-foreground">{t.expensesSection}</h2>
          <p className="text-sm text-muted-foreground mt-1">{t.comingSoon}</p>
        </section>
      </main>
    </AppShell>
  )
}
