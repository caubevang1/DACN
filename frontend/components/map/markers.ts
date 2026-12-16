import { divIcon, point, type DivIcon, type MarkerCluster } from "leaflet";

type PinState = { active?: boolean; closed?: boolean; deal?: boolean };

const escape = (s: string) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

/** Pill with the venue's name, pointing at the venue; a long name is cut with "…". Styled by .mb-pin in leaflet-theme.css. */
export function pinIcon(label: string, { active, closed, deal }: PinState = {}): DivIcon {
  const cls = ["mb-pin", active && "is-active", closed && "is-closed", deal && "has-deal"].filter(Boolean).join(" ");
  // iconSize null: no fixed box, the pill positions itself above the point
  return divIcon({ className: cls, html: `<span><span class="mb-pin-name">${escape(label)}</span></span>`, iconSize: null as unknown as undefined });
}

/** Round dot for a single venue. */
export function dotIcon(muted = false): DivIcon {
  return divIcon({ className: muted ? "mb-dot is-muted" : "mb-dot", iconSize: [18, 18] });
}

/** The user's own position. */
export function meIcon(): DivIcon {
  return divIcon({ className: "mb-me", iconSize: [16, 16] });
}

export function clusterIcon(cluster: MarkerCluster): DivIcon {
  return divIcon({ className: "mb-cluster", html: String(cluster.getChildCount()), iconSize: point(40, 40) });
}
