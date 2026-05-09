import { useState } from 'react'
import { useAuth } from '../../app/providers'
import { useToast } from '../../components/ui/Toast'
import {
  Dialog, DialogContent, DialogTitle, DialogDescription, DialogClose,
} from '../../components/ui/Dialog'
import { Button } from '../../components/ui/Button'
import { deleteExpense, ApiError, type ExpenseListItem as ExpenseListItemType } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.expense

interface DeleteExpenseDialogProps {
  expense: ExpenseListItemType
  groupId: string
  open: boolean
  onOpenChange: (open: boolean) => void
  onDeleted: () => void
}

export function DeleteExpenseDialog({
  expense,
  groupId,
  open,
  onOpenChange,
  onDeleted,
}: DeleteExpenseDialogProps) {
  const { accessToken } = useAuth()
  const showToast = useToast()
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleDelete() {
    if (!accessToken) return
    setDeleting(true)
    setError(null)
    try {
      await deleteExpense(accessToken, groupId, expense.id)
      showToast(t.deleteSuccess)
      onOpenChange(false)
      onDeleted()
    } catch (err) {
      if (err instanceof ApiError) {
        setError(resolveApiErrorMessage(err))
      } else {
        setError('Algo salió mal. Intenta de nuevo.')
      }
      setDeleting(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogTitle>{t.deleteTitle}</DialogTitle>
        <DialogDescription className="mt-2 text-sm text-muted-foreground">
          {t.deleteMessage}
        </DialogDescription>

        {error && (
          <p className="mt-3 text-sm text-destructive">{error}</p>
        )}

        <div className="mt-6 flex justify-end gap-3">
          <DialogClose asChild>
            <Button variant="outline" disabled={deleting}>{t.cancel}</Button>
          </DialogClose>
          <Button
            onClick={handleDelete}
            disabled={deleting}
            className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
          >
            {deleting ? '…' : t.deleteConfirm}
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  )
}
