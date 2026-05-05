import type { GroupResponse } from './api'
import { GroupListItem } from './GroupListItem'
import es from '../../locales/es.json'

const t = es.home

interface GroupListProps {
  groups: GroupResponse[]
}

export function GroupList({ groups }: GroupListProps) {
  return (
    <div className="py-4">
      <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">{t.groupsTitle}</h2>
      <ul className="flex flex-col gap-2">
        {groups.map((group) => (
          <GroupListItem key={group.id} group={group} />
        ))}
      </ul>
    </div>
  )
}
