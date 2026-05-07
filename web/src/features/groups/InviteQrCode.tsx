import { useEffect, useRef, useState } from 'react'
import QRCodeLib from 'qrcode'
import es from '../../locales/es.json'

const t = es.groups.invite

interface Props {
  url: string
}

export function InviteQrCode({ url }: Props) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    let cancelled = false
    QRCodeLib.toCanvas(canvasRef.current, url, {
      width: 256,
      margin: 1,
      color: { dark: '#1e293b', light: '#ffffff' },
      errorCorrectionLevel: 'M',
    }).catch(() => {
      if (!cancelled) setError(true)
    })
    return () => { cancelled = true }
  }, [url])

  if (error) {
    return <p className="text-sm text-destructive">{t.qrError}</p>
  }

  return (
    <div className="flex justify-center bg-white rounded-lg p-4">
      <canvas ref={canvasRef} className="w-64 h-64" aria-label="Código QR de invitación" />
    </div>
  )
}
