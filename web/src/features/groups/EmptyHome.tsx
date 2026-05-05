import { useNavigate } from 'react-router-dom'
import { Plus, Share2 } from 'lucide-react'
import { Button } from '../../components/ui/Button'
import { Skeleton } from '../../components/ui/Skeleton'
import es from '../../locales/es.json'

const t = es.home

interface EmptyHomeProps {
  state: 'loading' | 'error' | 'empty'
  error: string | null
  onRetry: () => void
}

export function EmptyHome({ state, error, onRetry }: EmptyHomeProps) {
  const navigate = useNavigate()

  if (state === 'loading') {
    return (
      <main className="py-8 space-y-4">
        <Skeleton className="h-12 w-full" />
        <Skeleton className="h-12 w-full" />
      </main>
    )
  }

  if (state === 'error') {
    return (
      <main className="py-8 space-y-4">
        <p className="text-sm text-destructive" aria-live="polite">{error}</p>
        <Button className="w-full" size="lg" onClick={onRetry}>
          {t.retryButton}
        </Button>
      </main>
    )
  }

  return (
    <main className="flex-1 flex flex-col items-center justify-center py-8 px-4 text-center space-y-8">
      <div className="space-y-3">
        <h1 className="text-3xl font-bold text-foreground">{t.emptyTitle}</h1>
        <p className="text-base text-muted-foreground max-w-xs mx-auto leading-relaxed">
          {t.emptySubtitle}
        </p>
      </div>

      <div className="w-full max-w-xs space-y-4">
        <Button
          className="w-full"
          size="lg"
          onClick={() => navigate('/groups/new')}
        >
          <Plus className="w-5 h-5" />
          {t.createGroup}
        </Button>
        <Button
          className="w-full bg-white"
          variant="outline"
          size="lg"
          onClick={() => navigate('/join')}
        >
          <Share2 className="w-5 h-5" />
          {t.joinGroup}
        </Button>
      </div>
    </main>
  )
}
