import { useNavigate } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { AppShell } from '../../app/AppShell'
import { PasteInviteField } from './PasteInviteField'
import { openInviteUrl } from '../../lib/invite'
import es from '../../locales/es.json'

const t = es.join

export function JoinEntryPage() {
  const navigate = useNavigate()

  return (
    <AppShell>
      <main className="py-6">
        <header className="grid grid-cols-[1fr_auto_1fr] items-center mb-6">
          <button
            type="button"
            onClick={() => navigate('/')}
            className="text-sm text-muted-foreground hover:text-foreground flex items-center gap-1 justify-start"
          >
            <ArrowLeft className="w-4 h-4" /> {t.back}
          </button>
          <div />
        </header>

        <div className="bg-card rounded-2xl p-6 shadow-sm border border-border">
          <h2 className="text-xl font-bold text-foreground mb-2">{t.entryTitle}</h2>
          <p className="text-sm text-muted-foreground mb-6">{t.entryInstruction}</p>
          <PasteInviteField onValidUrl={(url) => openInviteUrl(url, navigate)} />
        </div>
      </main>
    </AppShell>
  )
}
