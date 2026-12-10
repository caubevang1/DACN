import { cn } from "@/lib/utils";
import Logo from "../Logo";

/**
 * Style A header frame: 80px on md and up, logo on the left, `center` in the middle, `actions` on the right.
 * Below md the centre is dropped; with `below` (owner and admin pill navigation) the pills move to a scrolling
 * row under the bar below xl, where they no longer fit in the middle.
 */
export function HeaderFrame({
  center,
  actions,
  below,
  logoExtra,
  wideCenter,
  desktopOnly,
}: {
  center?: React.ReactNode;
  actions?: React.ReactNode;
  /** shown under the bar below xl instead of the centre */
  below?: React.ReactNode;
  /** next to the logo, e.g. the "Quản trị" badge */
  logoExtra?: React.ReactNode;
  /** the centre takes the free width (long pill navigation) instead of the middle third */
  wideCenter?: boolean;
  /** below md the page draws its own top bar (home search, map, venue, booking) */
  desktopOnly?: boolean;
}) {
  return (
    <header className={cn("sticky top-0 z-40 shrink-0 border-b border-divider bg-card", desktopOnly && "hidden md:block")}>
      <div
        className={cn(
          "grid h-14 items-center gap-4 px-5 md:h-20 md:px-12",
          "grid-cols-[1fr_auto]",
          below ? (wideCenter ? "xl:grid-cols-[auto_1fr_auto]" : "xl:grid-cols-[1fr_auto_1fr]") : "md:grid-cols-[1fr_auto_1fr]",
        )}
      >
        <div className="flex min-w-0 items-center gap-2">
          <Logo />
          {logoExtra}
        </div>
        <div
          className={cn("hidden min-w-0 self-stretch", below ? "xl:flex xl:items-center" : "md:flex md:items-center", wideCenter && "justify-center")}
        >
          {center}
        </div>
        <div className="flex items-center justify-end gap-2">{actions}</div>
      </div>
      {below && <div className="border-t border-divider xl:hidden">{below}</div>}
    </header>
  );
}
