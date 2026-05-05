import { useNavigate } from 'react-router-dom'
import { AppShell } from '../../app/AppShell'
import es from '../../locales/es.json'

const t = es.join

export function JoinPlaceholderPage() {
  const navigate = useNavigate()

  return (
    <AppShell>
      <main className="py-8 text-center space-y-4">
        <h1 className="text-lg font-semibold text-foreground">{t.placeholder}</h1>
        <button
          className="text-sm text-primary underline"
          onClick={() => navigate('/')}
        >
          {t.back}
        </button>
      </main>
    </AppShell>
  )
}
