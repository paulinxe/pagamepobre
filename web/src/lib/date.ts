export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('es', {
    day: 'numeric',
    month: 'numeric',
    year: 'numeric',
  })
}
