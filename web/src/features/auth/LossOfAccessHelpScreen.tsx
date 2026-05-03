import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../../app/providers'
import { Button } from '../../components/ui'
import es from '../../locales/es.json'

const h = es.auth.help

/**
 * Public route (Story 1.5): explains that access cannot be recovered through the product.
 */
export function LossOfAccessHelpScreen() {
  const { clearAuth } = useAuth()
  const navigate = useNavigate()

  function handleClearIdentityAndRegister() {
    clearAuth()
    navigate('/', { replace: true })
  }

  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-gradient-to-br from-background via-background to-[oklch(0.35_0.12_265/0.04)] px-6 py-12">
      <main className="w-full max-w-md">
        <h1 className="text-2xl font-bold text-foreground mb-4">{h.pageTitle}</h1>
        <p className="text-sm text-muted-foreground mb-8">{h.lead}</p>

        <section className="mb-6" aria-labelledby="help-section-recovery">
          <h2 id="help-section-recovery" className="text-lg font-semibold text-foreground mb-2">
            {h.sectionRecoveryTitle}
          </h2>
          <p className="text-sm text-muted-foreground leading-relaxed mb-3">{h.sectionRecoveryBody1}</p>
          <p className="text-sm text-muted-foreground leading-relaxed">{h.sectionRecoveryBody2}</p>
        </section>

        <section className="mb-6" aria-labelledby="help-section-social">
          <h2 id="help-section-social" className="text-lg font-semibold text-foreground mb-2">
            {h.sectionSocialTitle}
          </h2>
          <p className="text-sm text-muted-foreground leading-relaxed">{h.sectionSocialBody}</p>
        </section>

        <Button
          type="button"
          variant="secondary"
          onClick={handleClearIdentityAndRegister}
          className="mb-6 w-full"
        >
          {h.clearIdentityButton}
        </Button>

        <Link
          to="/"
          className="inline-flex text-sm font-medium text-primary underline-offset-4 hover:underline focus:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-sm"
        >
          {h.backToStart}
        </Link>
      </main>
    </div>
  )
}
