import { ChevronRight } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import type { GroupResponse } from './api'

interface GroupListItemProps {
  group: GroupResponse
}

export function GroupListItem({ group }: GroupListItemProps) {
  const navigate = useNavigate()
  const createdAt = new Date(group.createdAt).toLocaleDateString('es', {
    day: 'numeric',
    month: 'numeric',
    year: 'numeric',
  })

  return (
    <li className="bg-card rounded-2xl border border-border overflow-hidden">
      <button
        className="w-full flex items-center justify-between px-4 py-3 hover:bg-muted/50 transition-colors"
        onClick={() => navigate(`/groups/${group.id}`)}
      >
        <div className="flex flex-col items-start">
          <span className="font-medium text-foreground">{group.name}</span>
          <span className="text-xs text-muted-foreground mt-0.5">{createdAt}</span>
        </div>
        <ChevronRight className="w-4 h-4 text-muted-foreground shrink-0" />
      </button>
    </li>
  )
}
