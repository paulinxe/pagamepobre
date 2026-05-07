import { useRef, useState } from 'react'
import { Link, Copy, QrCode } from 'lucide-react'
import { useAuth } from '../../app/providers'
import { Button } from '../../components/ui/Button'
import {
  Sheet,
  SheetContent,
  SheetTitle,
  SheetDescription,
} from '../../components/ui/Sheet'
import { useToast } from '../../components/ui/Toast'
import { postInvite, ApiError } from './api'
import { InviteQrCode } from './InviteQrCode'
import es from '../../locales/es.json'

const t = es.groups.invite

interface Props {
  groupId: string
}

export function InviteShareActions({ groupId }: Props) {
  const { accessToken } = useAuth()
  const showToast = useToast()
  const copyButtonRef = useRef<HTMLButtonElement>(null)

  const [inviteUrl, setInviteUrl] = useState<string | null>(null)
  const [qrUrl, setQrUrl] = useState<string | null>(null)
  const [copying, setCopying] = useState(false)
  const [showFallback, setShowFallback] = useState(false)
  const [showQrSheet, setShowQrSheet] = useState(false)
  const [fetchError, setFetchError] = useState<string | null>(null)

  async function handleCopy() {
    setCopying(true)
    setFetchError(null)

    let url = inviteUrl
    if (!url) {
      try {
        const data = await postInvite(accessToken!, groupId)
        url = window.location.origin + '/join/' + data.token
        setInviteUrl(url)
        setQrUrl(url)
      } catch (err) {
        setCopying(false)
        setFetchError(err instanceof ApiError && err.status === 403
          ? t.error
          : t.error)
        return
      }
    }

    try {
      await navigator.clipboard.writeText(url)
      showToast(t.copied)
    } catch {
      setShowFallback(true)
    }
    setCopying(false)
  }

  async function handleShowQr() {
    if (qrUrl) {
      setShowQrSheet(true)
      return
    }
    try {
      const data = await postInvite(accessToken!, groupId)
      const url = window.location.origin + '/join/' + data.token
      setInviteUrl(url)
      setQrUrl(url)
      setShowQrSheet(true)
    } catch (err) {
      setFetchError(err instanceof ApiError && err.status === 403 ? t.error : t.error)
    }
  }

  async function retryClipboard() {
    if (!inviteUrl) return
    try {
      await navigator.clipboard.writeText(inviteUrl)
      setShowFallback(false)
      showToast(t.copied)
    } catch {
      // clipboard still denied — keep sheet open so user can copy manually
    }
  }

  function closeFallback() {
    setShowFallback(false)
    copyButtonRef.current?.focus()
  }

  return (
    <>
      <div className="flex flex-col gap-1">
        <div className="flex gap-2">
          <Button
            ref={copyButtonRef}
            variant="outline"
            size="lg"
            className="flex-1 gap-2"
            onClick={handleCopy}
            disabled={copying}
            aria-label={t.copyAriaLabel}
          >
            <Link className="w-4 h-4 shrink-0" />
            {copying ? t.loading : t.copy}
          </Button>
          <Button
            variant="outline"
            size="lg"
            className="flex-1 gap-2"
            onClick={handleShowQr}
            aria-label={t.qrButtonAriaLabel}
          >
            <QrCode className="w-4 h-4 shrink-0" />
            {t.qrButton}
          </Button>
        </div>

        {fetchError && (
          <p className="text-sm text-destructive" role="alert">{fetchError}</p>
        )}
      </div>

      <Sheet open={showFallback} onOpenChange={(open) => { if (!open) closeFallback() }}>
        <SheetContent>
          <SheetTitle>{t.fallbackTitle}</SheetTitle>
          <SheetDescription className="mt-1">{t.fallbackInstructions}</SheetDescription>
          <p
            className="text-sm text-foreground mt-3 break-all font-mono bg-muted rounded-lg px-3 py-2 select-all"
            style={{ userSelect: 'all', wordBreak: 'break-all' }}
          >
            {inviteUrl}
          </p>
          <div className="flex flex-col gap-2 mt-4">
            <Button onClick={retryClipboard} className="w-full gap-2">
              <Copy className="w-4 h-4" />
              {t.retryButton}
            </Button>
            <Button variant="secondary" className="w-full" onClick={closeFallback}>
              {t.close}
            </Button>
          </div>
        </SheetContent>
      </Sheet>

      <Sheet open={showQrSheet} onOpenChange={(open) => { if (!open) setShowQrSheet(false) }}>
        <SheetContent>
          <SheetTitle className="font-bold">{t.qrTitle}</SheetTitle>
          <SheetDescription className="mt-1">{t.qrDescription}</SheetDescription>
          {qrUrl && (
            <div className="mt-4 flex justify-center">
              <InviteQrCode url={qrUrl} />
            </div>
          )}
          {showQrSheet && !qrUrl && (
            <div className="mt-4 flex justify-center">
              <p className="text-sm text-muted-foreground">{t.qrLoading}</p>
            </div>
          )}
          <Button variant="outline" size="lg" className="w-full mt-4 mb-2" onClick={() => setShowQrSheet(false)}>
            {t.close}
          </Button>
        </SheetContent>
      </Sheet>
    </>
  )
}
