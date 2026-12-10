import { cn } from "@/lib/utils";

/** Style A widths include the side padding: 1280 for lists and tools, 1120 for detail pages. */
const WIDTH = {
  narrow: "max-w-[488px]",
  form: "max-w-[864px]",
  detail: "max-w-[1120px]",
  default: "max-w-[1280px]",
  wide: "max-w-[1440px]",
} as const;

type Props = React.ComponentProps<"main"> & { width?: keyof typeof WIDTH };

/** Page body with the shared horizontal padding and max width. */
export function PageContainer({ width = "default", className, ...props }: Props) {
  return <main className={cn("mx-auto flex w-full flex-1 flex-col gap-8 px-5 py-6 md:px-12 md:py-10", WIDTH[width], className)} {...props} />;
}
