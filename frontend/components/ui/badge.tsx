import * as React from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { cn } from "@/lib/utils"
import { Slot } from "radix-ui"

const badgeVariants = cva(
  "inline-flex h-[22px] w-fit shrink-0 items-center justify-center gap-1.5 overflow-hidden rounded-full border px-2 text-xs leading-none font-medium whitespace-nowrap [&>svg]:pointer-events-none [&>svg]:size-3",
  {
    variants: {
      variant: {
        default: "border-transparent bg-primary text-primary-foreground",
        primary: "border-accent-border bg-accent text-accent-foreground",
        success: "border-success-border bg-success-soft text-success",
        warning: "border-warning-border bg-warning-soft text-warning",
        danger: "border-destructive-border bg-destructive-soft text-destructive-foreground",
        info: "border-info-border bg-info-soft text-info",
        neutral: "border-border bg-muted text-zinc-600",
        outline: "border-border bg-card text-zinc-700",
      },
    },
    defaultVariants: {
      variant: "neutral",
    },
  }
)

const dotVariants = {
  default: "bg-primary-foreground",
  primary: "bg-primary",
  success: "bg-success-dot",
  warning: "bg-warning-dot",
  danger: "bg-destructive",
  info: "bg-info-dot",
  neutral: "bg-zinc-400",
  outline: "bg-zinc-400",
} as const

type BadgeVariant = keyof typeof dotVariants

function Badge({
  className,
  variant = "neutral",
  dot = false,
  asChild = false,
  children,
  ...props
}: React.ComponentProps<"span"> &
  VariantProps<typeof badgeVariants> & {
    asChild?: boolean
    /** Leading colour dot, so status is never conveyed by colour alone. */
    dot?: boolean
  }) {
  const Comp = asChild ? Slot.Root : "span"

  return (
    <Comp
      data-slot="badge"
      data-variant={variant}
      className={cn(badgeVariants({ variant }), className)}
      {...props}
    >
      {dot && (
        <span
          aria-hidden
          className={cn("size-1.5 shrink-0 rounded-full", dotVariants[variant ?? "neutral"])}
        />
      )}
      {children}
    </Comp>
  )
}

export { Badge, badgeVariants }
export type { BadgeVariant }
