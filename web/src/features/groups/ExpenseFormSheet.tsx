import { useEffect, useState, useCallback } from 'react'
import { useAuth } from '../../app/providers'
import { useToast } from '../../components/ui/Toast'
import {
  Sheet,
  SheetTrigger,
  SheetContent,
  SheetTitle,
  SheetClose,
} from '../../components/ui/Sheet'
import { Button } from '../../components/ui/Button'
import { Input } from '../../components/ui/Input'
import { Label } from '../../components/ui/Label'
import { getGroupMembers, createExpense, type RosterMember, ApiError } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.expense

function parseAmount(raw: string): number | null {
  const normalized = raw.replace(',', '.').trim()
  const num = parseFloat(normalized)
  if (isNaN(num) || num <= 0) return null
  return Math.round(num * 100)
}

function formatMemberLabel(member: RosterMember, currentUserId: string | null): string {
  if (member.userId === currentUserId) {
    return `${member.displayName} (${t.you})`
  }
  return member.displayName
}

interface ExpenseFormSheetProps {
  groupId: string
  onCreated?: () => void
}

export function ExpenseFormSheet({ groupId, onCreated }: ExpenseFormSheetProps) {
  const { accessToken, userId } = useAuth()
  const showToast = useToast()

  const [open, setOpen] = useState(false)

  // Form state
  const [payerId, setPayerId] = useState<string>('')
  const [amount, setAmount] = useState('')
  const [participantIds, setParticipantIds] = useState<string[]>([])
  const [description, setDescription] = useState('')

  // Members loading
  const [members, setMembers] = useState<RosterMember[]>([])
  const [loadingMembers, setLoadingMembers] = useState(false)
  const [membersError, setMembersError] = useState<string | null>(null)

  // Submit state
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)

  // Validation errors per field
  const [amountError, setAmountError] = useState<string | null>(null)
  const [payerError, setPayerError] = useState<string | null>(null)
  const [participantsError, setParticipantsError] = useState<string | null>(null)
  const [descriptionError, setDescriptionError] = useState<string | null>(null)

  const resetForm = useCallback(() => {
    setAmount('')
    setDescription('')
    setSubmitError(null)
    setAmountError(null)
    setPayerError(null)
    setParticipantsError(null)
    setDescriptionError(null)
    setSubmitting(false)
  }, [])

  const fetchMembers = useCallback(() => {
    if (!accessToken) return
    setLoadingMembers(true)
    setMembersError(null)
    getGroupMembers(accessToken, groupId)
      .then((res) => {
        const list = res.members
        setMembers(list)
        // Default payer to current user if present in roster, otherwise first member
        const defaultPayer = list.find((m) => m.userId === userId)?.id ?? list[0]?.id ?? ''
        setPayerId(defaultPayer)
        setParticipantIds(defaultPayer ? [defaultPayer] : [])
      })
      .catch(() => {
        setMembersError(t.errorLoadMembers)
      })
      .finally(() => {
        setLoadingMembers(false)
      })
  }, [accessToken, groupId, userId])

  // Reset and fetch members whenever the sheet opens
  useEffect(() => {
    if (open) {
      resetForm()
      fetchMembers()
    }
  }, [open, resetForm, fetchMembers])

  function validate(): boolean {
    let valid = true

    const amountCents = parseAmount(amount)
    if (amountCents === null) {
      setAmountError(t.errorAmountInvalid)
      valid = false
    } else {
      setAmountError(null)
    }

    if (!payerId) {
      setPayerError(t.errorPayerRequired)
      valid = false
    } else {
      setPayerError(null)
    }

    if (participantIds.length < 2) {
      setParticipantsError(t.errorNoParticipants)
      valid = false
    } else {
      setParticipantsError(null)
    }

    const trimmedDesc = description.trim()
    if (trimmedDesc.length > 200) {
      setDescriptionError(t.errorDescriptionTooLong)
      valid = false
    } else {
      setDescriptionError(null)
    }

    return valid
  }

  async function handleSubmit() {
    setSubmitError(null)
    if (!validate()) return
    if (!accessToken) return

    setSubmitting(true)
    const idempotencyKey = crypto.randomUUID()
    const amountCents = parseAmount(amount)!
    const trimmedDesc = description.trim()
    const bodyParticipantIds = Array.from(new Set([...participantIds, payerId]))

    try {
      await createExpense(accessToken, groupId, idempotencyKey, {
        payerId,
        amountCents,
        description: trimmedDesc,
        participantIds: bodyParticipantIds,
      })
      showToast(t.success)
      setOpen(false)
      onCreated?.()
    } catch (err) {
      if (err instanceof ApiError) {
        setSubmitError(resolveApiErrorMessage(err))
      } else {
        setSubmitError('Algo salió mal. Intenta de nuevo.')
      }
      setSubmitting(false)
    }
  }

  function handlePayerChange(newPayerId: string) {
    setPayerId(newPayerId)
    setParticipantIds((prev) => {
      const filtered = prev.filter((id) => id !== payerId)
      return [...new Set([...filtered, newPayerId])]
    })
  }

  function toggleParticipant(id: string) {
    if (id === payerId) return
    setParticipantIds((prev) => {
      if (prev.includes(id)) {
        return prev.filter((pid) => pid !== id)
      }
      return [...prev, id]
    })
  }

  return (
    <Sheet open={open} onOpenChange={setOpen}>
      <SheetTrigger asChild>
        <Button size="lg" className="flex-1 gap-2">
          <svg
            xmlns="http://www.w3.org/2000/svg"
            width="16"
            height="16"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            className="w-4 h-4 shrink-0"
          >
            <path d="M5 12h14" />
            <path d="M12 5v14" />
          </svg>
          {es.groups.hub.addExpense}
        </Button>
      </SheetTrigger>

      <SheetContent className="flex flex-col max-h-[90dvh] overflow-hidden">
        <div className="flex items-center justify-between mb-4">
          <SheetTitle className="text-lg font-semibold">{t.title}</SheetTitle>
          <SheetClose asChild>
            <button
              type="button"
              className="text-sm text-muted-foreground hover:text-foreground"
              aria-label={t.cancel}
            >
              {t.cancel}
            </button>
          </SheetClose>
        </div>

        <div className="flex-1 overflow-y-auto space-y-5 pr-1 pl-1 pb-1">
          {/* Amount */}
          <div>
            <Label htmlFor="expense-amount" className="mb-2">
              {t.amountLabel}
            </Label>
            <Input
              id="expense-amount"
              inputMode="decimal"
              placeholder={t.amountPlaceholder}
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              aria-invalid={amountError ? 'true' : 'false'}
              aria-describedby={amountError ? 'amount-error' : undefined}
              autoComplete="off"
            />
            {amountError && (
              <p id="amount-error" className="text-sm text-destructive mt-1" role="alert">
                {amountError}
              </p>
            )}
          </div>

          {/* Payer selector */}
          <div>
            <Label htmlFor="expense-payer" className="mb-2">
              {t.payerLabel}
            </Label>
            {loadingMembers ? (
              <div className="h-10 bg-muted rounded-lg animate-pulse" />
            ) : membersError ? (
              <p className="text-sm text-destructive" role="alert">
                {membersError}
              </p>
            ) : (
              <select
                id="expense-payer"
                value={payerId}
                onChange={(e) => handlePayerChange(e.target.value)}
                className="w-full px-4 py-3 rounded-lg border border-input bg-background text-foreground focus:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                aria-invalid={payerError ? 'true' : 'false'}
                aria-describedby={payerError ? 'payer-error' : undefined}
              >
                {members.map((m) => (
                  <option key={m.id} value={m.id}>
                    {formatMemberLabel(m, userId)}
                  </option>
                ))}
              </select>
            )}
            {payerError && (
              <p id="payer-error" className="text-sm text-destructive mt-1" role="alert">
                {payerError}
              </p>
            )}
          </div>

          {/* Participant selector */}
          <fieldset>
            <legend className="block text-sm font-medium text-foreground mb-2">
              {t.participantsLabel}
            </legend>
            <p className="text-xs text-muted-foreground mb-2">{t.participantsHint}</p>

            {loadingMembers ? (
              <div className="space-y-2">
                <div className="h-8 bg-muted rounded-lg animate-pulse" />
                <div className="h-8 bg-muted rounded-lg animate-pulse" />
                <div className="h-8 bg-muted rounded-lg animate-pulse" />
              </div>
            ) : membersError ? (
              <div className="space-y-2">
                <p className="text-sm text-destructive" role="alert">
                  {membersError}
                </p>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={fetchMembers}
                >
                  {t.retry}
                </Button>
              </div>
            ) : (
              <div className="space-y-2">
                {members.map((member) => {
                  const isPayer = member.id === payerId
                  const checked = participantIds.includes(member.id)
                  return (
                    <label
                      key={member.id}
                      className={`flex items-center gap-3 px-3 py-2 rounded-lg border ${isPayer ? 'bg-muted border-transparent opacity-70' : 'border-input bg-background'} `}
                    >
                      <input
                        type="checkbox"
                        checked={checked}
                        disabled={isPayer}
                        onChange={() => toggleParticipant(member.id)}
                        className="w-4 h-4 accent-primary"
                      />
                      <span className="text-sm text-foreground">
                        {formatMemberLabel(member, userId)}
                      </span>
                      {isPayer && (
                        <span className="ml-auto text-xs text-muted-foreground">
                          {t.you}
                        </span>
                      )}
                    </label>
                  )
                })}
              </div>
            )}
            {participantsError && (
              <p id="participants-error" className="text-sm text-destructive mt-1" role="alert">
                {participantsError}
              </p>
            )}
          </fieldset>

          {/* Description */}
          <div>
            <Label htmlFor="expense-description" className="mb-2">
              {t.descriptionLabel}
            </Label>
            <Input
              id="expense-description"
              placeholder={t.descriptionPlaceholder}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              maxLength={200}
              aria-invalid={descriptionError ? 'true' : 'false'}
              aria-describedby={descriptionError ? 'description-error' : undefined}
              autoComplete="off"
            />
            {descriptionError && (
              <p id="description-error" className="text-sm text-destructive mt-1" role="alert">
                {descriptionError}
              </p>
            )}
          </div>

          {/* Submit error */}
          {submitError && (
            <p className="text-sm text-destructive" role="alert">
              {submitError}
            </p>
          )}
        </div>

        {/* Sticky footer */}
        <div className="sticky bottom-0 bg-card pt-3 pb-2 -mx-6 px-6 border-t border-border mt-2">
          <Button
            type="button"
            className="w-full"
            disabled={submitting || loadingMembers || !!membersError}
            onClick={handleSubmit}
          >
            {submitting ? '…' : t.submit}
          </Button>
        </div>
      </SheetContent>
    </Sheet>
  )
}
