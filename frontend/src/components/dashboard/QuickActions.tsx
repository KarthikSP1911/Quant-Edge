import Link from 'next/link'
import { Bot, Building2, ListOrdered } from 'lucide-react'

const actions = [
  {
    href: '/companies',
    label: 'Browse companies',
    description: 'Discover and research stocks',
    icon: Building2,
  },
  { href: '/research', label: 'Ask research', description: 'Get an AI research report', icon: Bot },
  {
    href: '/orders',
    label: 'Place an order',
    description: 'Buy or sell from a stock page',
    icon: ListOrdered,
  },
]

/** A slim row of shortcuts; the sidebar and Ctrl+K palette cover the rest. */
export default function QuickActions() {
  return (
    <nav aria-label="Quick actions" className="flex flex-wrap gap-2">
      {actions.map((action) => (
        <Link
          key={action.href}
          href={action.href}
          title={action.description}
          className="inline-flex items-center gap-2 rounded-full border border-[var(--color-border)] bg-[var(--color-card-bg)] px-3.5 py-1.5 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:border-[var(--color-accent-blue)] hover:text-[var(--color-accent-blue)]"
        >
          <action.icon className="size-4" />
          {action.label}
        </Link>
      ))}
    </nav>
  )
}
