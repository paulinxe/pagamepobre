// Sheet = Dialog that slides from bottom — mobile-native pattern (UX-DR16).
// Current implementation re-exports Dialog primitives; animation is deferred to later epics.
// safe-area bottom padding ensures content clears the home indicator on notched devices.

import { forwardRef } from 'react'
import * as DialogPrimitive from '@radix-ui/react-dialog'
import { DialogOverlay, DialogPortal } from './Dialog'

export const Sheet = DialogPrimitive.Root
export const SheetTrigger = DialogPrimitive.Trigger
export const SheetClose = DialogPrimitive.Close
export const SheetTitle = DialogPrimitive.Title
export const SheetDescription = DialogPrimitive.Description

export const SheetContent = forwardRef<
  React.ElementRef<typeof DialogPrimitive.Content>,
  React.ComponentPropsWithoutRef<typeof DialogPrimitive.Content>
>(({ className = '', children, ...props }, ref) => (
  <DialogPortal>
    <DialogOverlay />
    <DialogPrimitive.Content
      ref={ref}
      className={`fixed inset-x-0 bottom-0 z-50 bg-card rounded-t-2xl p-6 pb-safe shadow-lg border-t border-border focus:outline-none ${className}`}
      {...props}
    >
      {children}
    </DialogPrimitive.Content>
  </DialogPortal>
))
SheetContent.displayName = 'SheetContent'
