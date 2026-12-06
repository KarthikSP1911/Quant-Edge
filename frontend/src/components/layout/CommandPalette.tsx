'use client'

import { useEffect } from 'react'
import { useRouter } from 'next/navigation'
import { useTheme } from 'next-themes'
import { Bell, FlaskConical, Monitor, Moon, Sun } from 'lucide-react'
import {
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
  CommandSeparator,
  CommandShortcut,
} from '@/components/ui/command'
import { useCompanies } from '@/hooks/useCompanies'
import { NAV_ITEMS } from './navigation'

interface CommandPaletteProps {
  open: boolean
  onOpenChange: (open: boolean) => void
}

/** ⌘K / Ctrl+K: jump to any page or stock, or run a quick action. */
export default function CommandPalette({ open, onOpenChange }: CommandPaletteProps) {
  const router = useRouter()
  const { setTheme } = useTheme()
  const { data: companies } = useCompanies()

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key.toLowerCase() === 'k' && (event.metaKey || event.ctrlKey)) {
        event.preventDefault()
        onOpenChange(!open)
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [open, onOpenChange])

  const run = (action: () => void) => {
    onOpenChange(false)
    action()
  }

  return (
    <CommandDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Search QuantEdge"
      description="Jump to a page or a stock, or run an action"
    >
      <CommandInput placeholder="Search pages, stocks and actions…" />
      <CommandList>
        <CommandEmpty>No results.</CommandEmpty>

        <CommandGroup heading="Pages">
          {NAV_ITEMS.map((item) => (
            <CommandItem
              key={item.href}
              value={`page ${item.label} ${(item.keywords ?? []).join(' ')}`}
              onSelect={() => run(() => router.push(item.href))}
            >
              <item.icon />
              {item.label}
            </CommandItem>
          ))}
        </CommandGroup>

        {companies && companies.length > 0 && (
          <>
            <CommandSeparator />
            <CommandGroup heading="Stocks">
              {companies.map((company) => (
                <CommandItem
                  key={company.symbol}
                  value={`stock ${company.symbol} ${company.name} ${company.sector}`}
                  onSelect={() => run(() => router.push(`/stocks/${company.symbol}`))}
                >
                  <span className="w-14 shrink-0 font-mono text-xs font-semibold text-[var(--color-accent-blue)]">
                    {company.symbol}
                  </span>
                  <span className="truncate">{company.name}</span>
                  <CommandShortcut>{company.sector}</CommandShortcut>
                </CommandItem>
              ))}
            </CommandGroup>
          </>
        )}

        <CommandSeparator />
        <CommandGroup heading="Actions">
          <CommandItem value="action new alert" onSelect={() => run(() => router.push('/alerts'))}>
            <Bell /> Create a price alert
          </CommandItem>
          <CommandItem
            value="action run backtest strategy"
            onSelect={() => run(() => router.push('/backtest'))}
          >
            <FlaskConical /> Run a backtest
          </CommandItem>
          <CommandItem value="theme light mode" onSelect={() => run(() => setTheme('light'))}>
            <Sun /> Light theme
          </CommandItem>
          <CommandItem value="theme dark mode" onSelect={() => run(() => setTheme('dark'))}>
            <Moon /> Dark theme
          </CommandItem>
          <CommandItem value="theme system mode" onSelect={() => run(() => setTheme('system'))}>
            <Monitor /> System theme
          </CommandItem>
        </CommandGroup>
      </CommandList>
    </CommandDialog>
  )
}
