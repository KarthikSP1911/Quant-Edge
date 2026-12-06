'use client'

import { useState } from 'react'
import { usePathname, useRouter } from 'next/navigation'
import { ArrowLeft, Search } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Separator } from '@/components/ui/separator'
import { SidebarTrigger } from '@/components/ui/sidebar'
import CommandPalette from './CommandPalette'
import ThemeToggle from './ThemeToggle'
import { describePath } from './navigation'

/** The bar above every app page: sidebar toggle, back control, page title, search and theme. */
export default function AppTopbar() {
  const pathname = usePathname()
  const router = useRouter()
  const [paletteOpen, setPaletteOpen] = useState(false)
  const { title, nested } = describePath(pathname)

  return (
    <header className="flex h-12 shrink-0 items-center gap-2 border-b border-[var(--color-border)] bg-[var(--color-page-bg)]/80 px-3 backdrop-blur-md sm:px-4">
      <SidebarTrigger className="size-8" />
      <Separator orientation="vertical" className="mx-1 data-[orientation=vertical]:h-5" />

      {nested && (
        <Button
          variant="ghost"
          size="sm"
          onClick={() => router.back()}
          className="gap-1 px-2 text-[var(--color-text-secondary)]"
        >
          <ArrowLeft className="size-4" />
          <span className="hidden sm:inline">Back</span>
        </Button>
      )}
      <p className="truncate text-sm font-semibold text-[var(--color-text-primary)]">{title}</p>

      <div className="ml-auto flex items-center gap-1.5">
        <Button
          variant="outline"
          onClick={() => setPaletteOpen(true)}
          aria-label="Search pages and stocks"
          className="h-8 gap-2 bg-[var(--color-card-bg)] px-2.5 text-[var(--color-text-secondary)] sm:w-64 sm:justify-start"
        >
          <Search className="size-4" />
          <span className="hidden text-sm font-normal sm:inline">Search…</span>
          <kbd className="ml-auto hidden rounded border border-[var(--color-border)] bg-[var(--color-sidebar-hover)] px-1.5 font-mono text-[10px] font-medium sm:inline">
            Ctrl K
          </kbd>
        </Button>
        <ThemeToggle />
      </div>

      <CommandPalette open={paletteOpen} onOpenChange={setPaletteOpen} />
    </header>
  )
}
