import { useNavigate } from 'react-router-dom'
import { Clock, ChevronRight } from 'lucide-react'
import es from '../../locales/es.json'

const t = es.groups

interface PendingJoinBannerProps {
  count: number
  groupId: string
}

export function PendingJoinBanner({ count, groupId }: PendingJoinBannerProps) {
  const navigate = useNavigate()

  const label =
    count === 1
      ? t.pendingBannerSingular
      : t.pendingBanner.replace('{count}', String(count))

  return (
    <button
      onClick={() => navigate(`/groups/${groupId}/pending`)}
      className="w-full flex items-center gap-2 rounded-xl bg-amber-50 border border-amber-300 px-4 py-3 text-amber-800"
      aria-label={t.pendingBannerAria.replace('{count}', String(count))}
    >
      <Clock className="w-4 h-4 shrink-0" aria-hidden="true" />
      <span className="text-sm font-medium">{label}</span>
      <span className="ml-auto flex items-center gap-1 text-sm">
        {t.seePending}
        <ChevronRight className="w-4 h-4" aria-hidden="true" />
      </span>
    </button>
  )
}
