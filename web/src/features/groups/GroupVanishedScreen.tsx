import { useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import es from '../../locales/es.json'

const t = es.groups.hub

export function GroupVanishedScreen() {
  const navigate = useNavigate()
  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-center px-4">
      <div className="w-full max-w-md text-center space-y-4">
        <h1 className="text-lg font-semibold text-foreground">{t.vanishedTitle}</h1>
        <p className="text-sm text-muted-foreground">{t.vanishedMessage}</p>
        <Button
          size="lg"
          className="w-full mt-4"
          onClick={() => navigate('/', { replace: true })}
        >
          {t.backToHome}
        </Button>
      </div>
    </div>
  )
}
