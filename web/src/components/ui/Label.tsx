import { forwardRef } from 'react'
import * as LabelPrimitive from '@radix-ui/react-label'

export const Label = forwardRef<
  React.ElementRef<typeof LabelPrimitive.Root>,
  React.ComponentPropsWithoutRef<typeof LabelPrimitive.Root>
>(({ className = '', ...props }, ref) => (
  <LabelPrimitive.Root
    ref={ref}
    className={`block text-sm font-medium text-foreground ${className}`}
    {...props}
  />
))
Label.displayName = 'Label'
