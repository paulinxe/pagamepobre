import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { Input } from '../../components/ui/Input'
import { Label } from '../../components/ui/Label'
import { parseInviteToken } from '../../lib/invite'
import es from '../../locales/es.json'

const t = es.join

interface PasteInviteFieldProps {
  onValidUrl: (url: string) => void
}

export function PasteInviteField({ onValidUrl }: PasteInviteFieldProps) {
  const [value, setValue] = useState('')
  const [error, setError] = useState<string | null>(null)

  function handleSubmit(e: React.SyntheticEvent) {
    e.preventDefault()
    const trimmed = value.trim()
    const token = parseInviteToken(trimmed, window.location.origin)
    if (token) {
      setError(null)
      onValidUrl(trimmed)
    } else {
      setError(t.invalidUrl)
    }
  }

  return (
    <form onSubmit={handleSubmit} noValidate className="space-y-4">
      <div>
        <Label htmlFor="invite-url" className="mb-2">{t.pasteLabel}</Label>
        <Input
          id="invite-url"
          type="url"
          value={value}
          onChange={(e) => { setValue(e.target.value); setError(null) }}
          placeholder={t.pastePlaceholder}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? 'paste-error' : undefined}
          autoComplete="off"
        />
        {error && (
          <p id="paste-error" role="alert" className="text-sm text-destructive mt-1">
            {error}
          </p>
        )}
      </div>
      <Button type="submit" className="w-full h-12 text-base rounded-xl">
        {t.pasteButton}
      </Button>
    </form>
  )
}
