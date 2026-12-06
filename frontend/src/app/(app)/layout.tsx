import AppSidebar from '@/components/layout/AppSidebar'
import AppTopbar from '@/components/layout/AppTopbar'
import OrderStreamListener from '@/components/layout/OrderStreamListener'
import ChatWidget from '@/components/layout/ChatWidget'
import MarketStatusBanner from '@/components/layout/MarketStatusBanner'
import { SidebarInset, SidebarProvider } from '@/components/ui/sidebar'

export default function AppLayout({ children }: { children: React.ReactNode }) {
  return (
    <SidebarProvider>
      <OrderStreamListener />
      <AppSidebar />
      <SidebarInset className="min-w-0 bg-[var(--color-page-bg)]">
        <div className="sticky top-0 z-40 flex flex-col">
          <MarketStatusBanner />
          <AppTopbar />
        </div>
        <div className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-8 lg:px-10">{children}</div>
      </SidebarInset>
      <ChatWidget />
    </SidebarProvider>
  )
}
