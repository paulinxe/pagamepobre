import { useEffect, useRef, useState } from 'react'
import { useAuth } from '../../app/providers'
import { getExpenses, ApiError, type ExpenseListItem as ExpenseListItemType } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import { ExpenseListItem } from './ExpenseListItem'
import { EditExpenseSheet } from './EditExpenseSheet'
import es from '../../locales/es.json'

const t = es.expenseList

interface ExpenseListProps {
  groupId: string
  refreshKey: number
  onTotalChange?: (total: number | null) => void
}

export function ExpenseList({ groupId, refreshKey, onTotalChange }: ExpenseListProps) {
  const { accessToken: token } = useAuth()

  const [items, setItems] = useState<ExpenseListItemType[]>([])
  const [nextCursor, setNextCursor] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [loadMoreError, setLoadMoreError] = useState<string | null>(null)
  const [editingExpense, setEditingExpense] = useState<ExpenseListItemType | null>(null)

  const sentinelRef = useRef<HTMLDivElement>(null)

  const fetchPage1 = async () => {
    setLoading(true)
    setError(null)
    setItems([])
    setNextCursor(null)
    setLoadMoreError(null)
    onTotalChange?.(null)
    try {
      const res = await getExpenses(token!, groupId)
      setItems(res.items)
      setNextCursor(res.nextCursor)
      onTotalChange?.(res.totalAmountCents)
    } catch (err) {
      if (err instanceof ApiError) {
        setError(resolveApiErrorMessage(err))
      } else {
        setError(t.errorLoading)
      }
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    fetchPage1()
  }, [groupId, refreshKey])

  useEffect(() => {
    const el = sentinelRef.current
    if (!el || !nextCursor || loadingMore) return
    const observer = new IntersectionObserver(([entry]) => {
      if (entry.isIntersecting) loadMore()
    }, { rootMargin: '100px' })
    observer.observe(el)
    return () => observer.disconnect()
  }, [nextCursor, loadingMore])

  const loadMore = async () => {
    if (!nextCursor || loadingMore) return
    setLoadingMore(true)
    setLoadMoreError(null)
    try {
      const res = await getExpenses(token!, groupId, nextCursor)
      setItems(prev => [...prev, ...res.items])
      setNextCursor(res.nextCursor)
    } catch (err) {
      if (err instanceof ApiError) {
        setLoadMoreError(resolveApiErrorMessage(err))
      } else {
        setLoadMoreError(t.errorLoading)
      }
    } finally {
      setLoadingMore(false)
    }
  }

  if (loading) {
    return (
      <div className="space-y-2">
        {Array.from({ length: 3 }).map((_, i) => (
          <div key={i} className="h-12 rounded bg-muted animate-pulse mb-2" />
        ))}
      </div>
    )
  }

  if (error) {
    return (
      <div className="py-4 text-center">
        <p className="text-sm text-destructive mb-2">{error}</p>
        <button onClick={fetchPage1} className="text-sm text-primary underline">{t.retry}</button>
      </div>
    )
  }

  if (items.length === 0) {
    return (
      <p className="text-sm text-muted-foreground py-2">{t.empty}</p>
    )
  }

  return (
    <div>
      {items.map(expense => (
        <ExpenseListItem
          key={expense.id}
          expense={expense}
          onEdit={() => setEditingExpense(expense)}
        />
      ))}
      {editingExpense && (
        <EditExpenseSheet
          key={editingExpense.id}
          expense={editingExpense}
          groupId={groupId}
          open={true}
          onOpenChange={(open) => { if (!open) setEditingExpense(null) }}
          onUpdated={() => {
            setEditingExpense(null)
            fetchPage1()
          }}
        />
      )}
      {nextCursor && <div ref={sentinelRef} className="h-1" />}
      {loadingMore && <p className="text-xs text-muted-foreground text-center py-2">{t.loadingMore}</p>}
      {loadMoreError && <p className="text-xs text-destructive text-center py-2">{loadMoreError}</p>}
    </div>
  )
}
