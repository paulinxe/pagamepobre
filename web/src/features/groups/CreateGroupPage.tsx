import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { AppShell } from '../../app/AppShell'
import { Button } from '../../components/ui/Button'
import { Input } from '../../components/ui/Input'
import { Label } from '../../components/ui/Label'
import { createGroup, ApiError, type GroupResponse } from './api'
import { resolveApiErrorMessage } from '../../lib/errors'
import es from '../../locales/es.json'

const t = es.groups.create

function validateName(value: string): string | null {
  const trimmed = value.trim()
  if (trimmed.length === 0) return t.nameRequired
  if (trimmed.length < 2) return t.nameTooShort
  if (trimmed.length > 50) return t.nameTooLong
  return null
}

function validateDisplayName(value: string): string | null {
  const trimmed = value.trim()
  if (trimmed.length === 0) return t.displayNameRequired
  if (trimmed.length < 2) return t.displayNameTooShort
  if (trimmed.length > 50) return t.displayNameTooLong
  return null
}

export function CreateGroupPage() {
  const navigate = useNavigate()
  const { accessToken } = useAuth()
  const [name, setName] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  function handleSubmit(e: FormEvent) {
    e.preventDefault()

    const nameError = validateName(name)
    if (nameError) {
      setError(nameError)
      return
    }

    const displayNameError = validateDisplayName(displayName)
    if (displayNameError) {
      setError(displayNameError)
      return
    }

    setError(null)
    setLoading(true)

    const token = accessToken!
    createGroup(token, name.trim(), displayName.trim())
      .then((group: GroupResponse) => {
        navigate(`/groups/${group.id}`, { state: { group } })
      })
      .catch((err: unknown) => {
        if (err instanceof ApiError) {
          setError(resolveApiErrorMessage(err))
        } else {
          setError(t.errorGeneric)
        }
      })
      .finally(() => {
        setLoading(false)
      })
  }

  return (
    <AppShell>
      <main className="py-6">
        <header className="grid grid-cols-[1fr_auto_1fr] items-center mb-6">
          <button
            type="button"
            onClick={() => navigate(-1)}
            disabled={loading}
            className="text-sm text-muted-foreground hover:text-foreground flex items-center gap-1 justify-start disabled:opacity-60"
          >
            <ArrowLeft className="w-4 h-4" /> {t.backLabel}
          </button>
          <div />
        </header>

        <div className="bg-card rounded-2xl p-6 shadow-sm border border-border">
          <h2 className="text-xl font-bold text-foreground mb-6">{t.cardTitle}</h2>

          <form onSubmit={handleSubmit} noValidate className="space-y-5">
            <div>
              <Label htmlFor="group-name" className="mb-2">{t.nameLabel}</Label>
              <Input
                id="group-name"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder={t.namePlaceholder}
                autoComplete="off"
                maxLength={50}
              />
              <p className="text-sm text-muted-foreground mt-2">{t.nameHint}</p>
            </div>
            <div>
              <Label htmlFor="group-display-name" className="mb-2">{t.displayNameLabel}</Label>
              <Input
                id="group-display-name"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                placeholder={t.displayNamePlaceholder}
                autoComplete="off"
                maxLength={50}
              />
            </div>
            {error && (
              <p className="text-sm text-destructive" aria-live="polite" role="alert">{error}</p>
            )}
            <div className="pt-2">
              <Button type="submit" disabled={loading} className="w-full h-14 text-base rounded-xl">
                {loading ? '…' : t.submit}
              </Button>
            </div>
          </form>
        </div>

        <p className="text-sm text-muted-foreground text-center mt-6 px-2">
          {t.footerNote}
        </p>
      </main>
    </AppShell>
  )
}
