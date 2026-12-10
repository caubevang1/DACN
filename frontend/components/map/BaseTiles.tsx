"use client";

import { createElementObject, createLayerComponent, type LayerProps } from "@react-leaflet/core";
import { maplibreGL } from "@maplibre/maplibre-gl-leaflet";
import type L from "leaflet";
import type { StyleSpecification } from "maplibre-gl";
import "maplibre-gl/dist/maplibre-gl.css";
import { MAP_ATTRIBUTION, MAP_STYLE_URL, MAX_ZOOM } from "@/lib/map/config";
import { adaptStyle } from "@/lib/map/style";

/** Paper colour of the Liberty style, shown until its tiles arrive. */
const BLANK: StyleSpecification = {
  version: 8,
  sources: {},
  layers: [{ id: "background", type: "background", paint: { "background-color": "#f8f4f0" } }],
};

/** The one base map every map uses: OpenFreeMap vector tiles drawn by MapLibre under the Leaflet layers. */
const BaseTiles = createLayerComponent<L.MaplibreGL, LayerProps>(function create(_props, context) {
  const layer = maplibreGL({ style: BLANK, maxZoom: MAX_ZOOM, attributionControl: { customAttribution: MAP_ATTRIBUTION } });
  // the GL map is (re)created each time the layer is added
  layer.on("add", () => layer.getMaplibreMap().setStyle(MAP_STYLE_URL, { transformStyle: (_previous, next) => adaptStyle(next) }));
  return createElementObject(layer, context);
});

export default BaseTiles;
