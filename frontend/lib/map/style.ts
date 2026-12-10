import type { LayerSpecification, StyleSpecification } from "maplibre-gl";

/** Vietnamese name when the map data has one, else the local name (Liberty prefers English). */
const VIETNAMESE_NAME = ["coalesce", ["get", "name:vi"], ["get", "name"]];

/** Shop, restaurant and transit icons would compete with the venue price pins. */
const HIDDEN_SOURCE_LAYERS = new Set(["poi"]);

/** Liberty's flat buildings stop at zoom 14, where 3D ones take over. */
const FLAT_BUILDINGS = "building";

function adaptLayer(layer: LayerSpecification): LayerSpecification {
  if (layer.id === FLAT_BUILDINGS) {
    const everyZoom = { ...layer };
    delete everyZoom.maxzoom;
    return everyZoom;
  }
  if (layer.type !== "symbol") return layer;
  if (layer["source-layer"] && HIDDEN_SOURCE_LAYERS.has(layer["source-layer"])) {
    return { ...layer, layout: { ...layer.layout, visibility: "none" } };
  }
  const text = layer.layout?.["text-field"];
  // road shields show the road number ("ref"), not a name
  if (text === undefined || !JSON.stringify(text).includes('"name')) return layer;
  return { ...layer, layout: { ...layer.layout, "text-field": VIETNAMESE_NAME } } as LayerSpecification;
}

/**
 * The base style as the app shows it: Vietnamese labels, no point-of-interest icons, and flat buildings at
 * every zoom (Leaflet looks straight down, where 3D buildings only show dark walls).
 */
export function adaptStyle(style: StyleSpecification): StyleSpecification {
  return { ...style, layers: style.layers.filter((l) => l.type !== "fill-extrusion").map(adaptLayer) };
}
