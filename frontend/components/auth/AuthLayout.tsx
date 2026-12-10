import { X } from "lucide-react";
import Link from "next/link";

type Props = {
  /** title in the bar of the card */
  title: string;
  /** big line at the top of the form */
  heading?: string;
  description?: React.ReactNode;
  /** the × in the bar goes here */
  closeHref?: string;
  /** under the form, inside the card */
  footer?: React.ReactNode;
  children: React.ReactNode;
};

/** Auth pages as a 520px card shaped like the site's dialogs: a bar with × and the title, then the form. */
export default function AuthLayout({ title, heading, description, closeHref = "/", footer, children }: Props) {
  return (
    <main className="flex flex-1 justify-center bg-muted px-4 pt-6 pb-16 md:px-8 md:pt-12">
      <div className="flex w-full max-w-[520px] flex-col self-start overflow-hidden rounded-modal bg-card shadow-modal">
        <div className="grid h-16 grid-cols-[40px_1fr_40px] items-center border-b border-divider px-4">
          <Link href={closeHref} aria-label="Đóng" className="flex size-8 items-center justify-center rounded-full hover:bg-muted">
            <X className="size-4" aria-hidden />
          </Link>
          <h1 className="text-center font-semibold">{title}</h1>
        </div>
        <div className="flex flex-col gap-4 p-6">
          {(heading || description) && (
            <div className="flex flex-col gap-1">
              {heading && <h2 className="text-[22px] leading-7 font-semibold">{heading}</h2>}
              {description && <p className="text-[15px] text-text-secondary">{description}</p>}
            </div>
          )}
          {children}
          {footer}
        </div>
      </div>
    </main>
  );
}
