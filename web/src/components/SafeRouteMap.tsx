import { useEffect, useRef, useState } from 'react';
import * as maplibregl from 'maplibre-gl';
import maplibreWorkerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?url';
import 'maplibre-gl/dist/maplibre-gl.css';
import { getTileProviderConfig } from '../config/mapConfig';
import { JourneyRouteDto } from '../services/journeysApi';

interface SafeRouteMapProps {
  origin?: { lat: number; lng: number };
  destination?: { lat: number; lng: number };
  currentPosition?: { lat: number; lng: number } | null;
  routes?: JourneyRouteDto[];
  selectedRouteId?: string;
}

export function SafeRouteMap({
  origin,
  destination,
  currentPosition,
  routes = [],
  selectedRouteId,
}: SafeRouteMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<maplibregl.Map | null>(null);
  const renderedLayerCountRef = useRef<number>(0);
  const markersRef = useRef<maplibregl.Marker[]>([]);
  const [tileError, setTileError] = useState<string | null>(null);
  const tileConfig = getTileProviderConfig();

  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;

    try {
      maplibregl.setWorkerUrl(maplibreWorkerUrl);
      const map = new maplibregl.Map({
        container: containerRef.current,
        style: tileConfig.styleUrl,
        center: [origin?.lng ?? 77.5946, origin?.lat ?? 12.9716],
        zoom: 13,
        attributionControl: false,
      });

      map.addControl(new maplibregl.NavigationControl(), 'top-right');
      map.addControl(
        new maplibregl.AttributionControl({ compact: true, customAttribution: tileConfig.attribution }),
        'bottom-right',
      );

      map.on('error', () => {
        setTileError('Vector map tiles temporarily unavailable; route metrics remain active.');
      });

      mapRef.current = map;
      return () => {
        map.remove();
        mapRef.current = null;
      };
    } catch {
      setTileError('Map renderer could not initialize in this environment.');
    }
  }, [tileConfig.styleUrl, tileConfig.attribution]);

  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;

    const renderRoutes = () => {
      const clearCount = Math.max(renderedLayerCountRef.current, routes.length);
      for (let idx = 0; idx < clearCount; idx += 1) {
        const sourceId = `route-src-${idx}`;
        const layerId = `route-layer-${idx}`;
        if (map.getLayer(layerId)) map.removeLayer(layerId);
        if (map.getSource(sourceId)) map.removeSource(sourceId);
      }
      renderedLayerCountRef.current = routes.length;

      routes.forEach((route, idx) => {
        const sourceId = `route-src-${idx}`;
        const layerId = `route-layer-${idx}`;

        try {
          const geometry = JSON.parse(route.routeGeometryGeoJson);
          map.addSource(sourceId, {
            type: 'geojson',
            data: { type: 'Feature', properties: {}, geometry },
          });
          const isSelected = route.id === selectedRouteId || (selectedRouteId == null && route.selected);
          map.addLayer({
            id: layerId,
            type: 'line',
            source: sourceId,
            paint: {
              'line-color': route.hazardWarningRequired
                ? '#dc2626'
                : isSelected
                  ? '#4f46e5'
                  : '#94a3b8',
              'line-width': isSelected ? 5 : 3,
              'line-opacity': isSelected ? 0.95 : 0.65,
            },
          });
        } catch {
          // Skip malformed geometry
        }
      });

      markersRef.current.forEach((m) => m.remove());
      markersRef.current = [];
      if (origin) {
        markersRef.current.push(
          new maplibregl.Marker({ color: '#10b981' }).setLngLat([origin.lng, origin.lat]).addTo(map),
        );
      }
      if (destination) {
        markersRef.current.push(
          new maplibregl.Marker({ color: '#ef4444' }).setLngLat([destination.lng, destination.lat]).addTo(map),
        );
      }
      if (currentPosition) {
        markersRef.current.push(
          new maplibregl.Marker({ color: '#4f46e5' })
            .setLngLat([currentPosition.lng, currentPosition.lat])
            .addTo(map),
        );
        map.flyTo({ center: [currentPosition.lng, currentPosition.lat], essential: true });
      } else if (origin) {
        map.flyTo({ center: [origin.lng, origin.lat], essential: true });
      }
    };

    if (map.isStyleLoaded()) {
      renderRoutes();
    } else {
      map.once('load', renderRoutes);
    }
  }, [routes, selectedRouteId, origin, destination, currentPosition]);

  return (
    <div className="relative rounded-2xl border border-slate-200 overflow-hidden bg-slate-100">
      <div ref={containerRef} className="w-full h-80" />
      {tileError && (
        <div className="absolute top-3 left-3 right-14 rounded-lg bg-amber-50 border border-amber-200 px-3 py-2 text-xs text-amber-900">
          {tileError}
        </div>
      )}
      <div className="bg-white border-t border-slate-200 px-3 py-1.5 text-[11px] text-slate-500 flex flex-wrap justify-between gap-2">
        <span>{tileConfig.attribution}</span>
        <span>{tileConfig.slaDisclaimer}</span>
      </div>
    </div>
  );
}
