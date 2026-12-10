export interface TileProviderConfig {
  providerId: 'openfreemap' | 'protomaps-pmtiles';
  styleUrl: string;
  attribution: string;
  slaDisclaimer: string;
}

export function getTileProviderConfig(): TileProviderConfig {
  const customStyle = import.meta.env.VITE_MAP_STYLE_URL as string | undefined;
  const providerId = (import.meta.env.VITE_TILE_PROVIDER as 'openfreemap' | 'protomaps-pmtiles' | undefined) || 'openfreemap';

  return {
    providerId,
    styleUrl: customStyle && customStyle.trim().length > 0
      ? customStyle.trim()
      : 'https://tiles.openfreemap.org/styles/liberty',
    attribution: '© OpenStreetMap contributors (ODbL) · Tiles via OpenFreeMap',
    slaDisclaimer:
      providerId === 'openfreemap'
        ? 'Public OpenFreeMap vector tiles have no contractual uptime SLA; self-hosted Protomaps PMTiles supported via VITE_MAP_STYLE_URL.'
        : 'Self-hosted Protomaps PMTiles vector tile source.',
  };
}
