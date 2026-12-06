import {
  Bell,
  Bot,
  BriefcaseBusiness,
  Building2,
  FlaskConical,
  Gauge,
  GitCompareArrows,
  History,
  LayoutDashboard,
  ListOrdered,
  MessageSquare,
  Star,
  Wallet,
  type LucideIcon,
} from 'lucide-react'

export interface NavItem {
  href: string
  label: string
  icon: LucideIcon
  /** Extra words the command palette matches on. */
  keywords?: string[]
}

export interface NavGroup {
  label: string
  items: NavItem[]
}

/** Every top-level page of the signed-in app, grouped as the sidebar shows them. */
export const NAV_GROUPS: NavGroup[] = [
  {
    label: 'Overview',
    items: [
      { href: '/dashboard', label: 'Dashboard', icon: LayoutDashboard, keywords: ['home'] },
      { href: '/portfolio', label: 'Portfolio', icon: BriefcaseBusiness, keywords: ['holdings'] },
      { href: '/watchlist', label: 'Watchlist', icon: Star, keywords: ['favourites'] },
    ],
  },
  {
    label: 'Trade',
    items: [
      { href: '/companies', label: 'Companies', icon: Building2, keywords: ['stocks', 'browse'] },
      { href: '/orders', label: 'Orders', icon: ListOrdered, keywords: ['limit', 'stop'] },
      { href: '/alerts', label: 'Alerts', icon: Bell, keywords: ['price', 'rsi', 'notify'] },
      { href: '/wallet', label: 'Wallet', icon: Wallet, keywords: ['top up', 'balance'] },
    ],
  },
  {
    label: 'Research',
    items: [
      { href: '/research', label: 'Research agent', icon: Bot, keywords: ['agent', 'ai'] },
      { href: '/chat', label: 'AI chat', icon: MessageSquare, keywords: ['assistant'] },
      { href: '/compare', label: 'Compare', icon: GitCompareArrows, keywords: ['comparison'] },
      { href: '/backtest', label: 'Backtest', icon: FlaskConical, keywords: ['strategy', 'sma'] },
      { href: '/model', label: 'Risk model', icon: Gauge, keywords: ['volatility', 'ml'] },
    ],
  },
  {
    label: 'Account',
    items: [{ href: '/activity', label: 'Activity', icon: History, keywords: ['audit', 'log'] }],
  },
]

export const NAV_ITEMS: NavItem[] = NAV_GROUPS.flatMap((group) => group.items)

export function isActivePath(pathname: string, href: string) {
  return pathname === href || pathname.startsWith(`${href}/`)
}

/** The page title for a path, and whether it is a nested page that needs a back control. */
export function describePath(pathname: string): { title: string; nested: boolean } {
  if (pathname.startsWith('/stocks/')) {
    return {
      title: decodeURIComponent(pathname.split('/')[2] ?? 'Stock').toUpperCase(),
      nested: true,
    }
  }
  if (pathname.startsWith('/portfolio/time-machine')) {
    return { title: 'Time machine', nested: true }
  }
  const item = NAV_ITEMS.find((i) => isActivePath(pathname, i.href))
  return { title: item?.label ?? 'QuantEdge', nested: item ? pathname !== item.href : false }
}
