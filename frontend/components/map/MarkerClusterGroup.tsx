"use client";

import { createElementObject, createLayerComponent, extendContext, type LayerProps } from "@react-leaflet/core";
import L from "leaflet";
import "leaflet.markercluster";
import "leaflet.markercluster/dist/MarkerCluster.css";
import type { ReactNode } from "react";
import { clusterIcon } from "./markers";

type Props = LayerProps & { children?: ReactNode };

/** Groups nearby markers into a numbered bubble (leaflet.markercluster), split again on zoom. */
const MarkerClusterGroup = createLayerComponent<L.MarkerClusterGroup, Props>(function create(_props, context) {
  const group = L.markerClusterGroup({
    maxClusterRadius: 48,
    showCoverageOnHover: false,
    spiderfyOnMaxZoom: true,
    iconCreateFunction: clusterIcon,
  });
  return createElementObject(group, extendContext(context, { layerContainer: group }));
});

export default MarkerClusterGroup;
