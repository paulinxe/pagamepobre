import type { ExpenseListItem as ExpenseListItemType } from './api'
import es from '../../locales/es.json'
import { ChevronRight } from 'lucide-react'

const t = es.expenseList

function formatAmountCents(cents: number): string {
    return new Intl.NumberFormat("es-ES", { style: "currency", currency: "EUR" }).format(
        (cents / 100)
    );
}

function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('es', { day: 'numeric', month: 'numeric', year: 'numeric' })
}

interface ExpenseListItemProps {
  expense: ExpenseListItemType
  onEdit: () => void
}

export function ExpenseListItem({ expense, onEdit }: ExpenseListItemProps) {
  return (
    <div className="flex items-center justify-between gap-3 p-3 rounded-xl bg-card border border-border mb-3" onClick={onEdit}>
      <div className="flex-1 min-w-0">
        <p className="text-base font-semibold text-foreground truncate">
          {expense.description || t.noDescription}
        </p>
        <p className="text-sm text-muted-foreground mt-0.5">
          {expense.payerDisplayName ? `${expense.payerDisplayName}` : ''}
          {' · '}{formatDate(expense.createdAt)}
        </p>
      </div>
      <span className="text-lg font-bold text-foreground shrink-0">
        {formatAmountCents(expense.amountCents)}
      </span>
      <button
        type="button"
        aria-label={es.expense.editButton}
        className="p-1 text-muted-foreground hover:text-foreground shrink-0"
      >
        <ChevronRight className="w-4 h-4" />
      </button>
    </div>
  )
}
