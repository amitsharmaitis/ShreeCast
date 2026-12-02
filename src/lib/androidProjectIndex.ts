export interface AndroidSourceNode {
  path: string;
  layer: string;
  summary: string;
}

export const ANDROID_PROJECT_TREE: AndroidSourceNode[] = [
  {
    path: 'app/src/main/java/com/shreecast/app/casting/DeviceDiscoveryService.kt',
    layer: 'DLNA Discovery',
    summary: 'Binds jUPnP AndroidUpnpServiceImpl, listens to Registry updates, deduplicates by UDN, and inspects AVTransport / RenderingControl services.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/casting/LocalMediaHttpServer.kt',
    layer: 'HTTP Media Server',
    summary: 'Binds ephemeral ServerSocket to the WiFi LAN IPv4 address with a 128-bit cryptographic token path and strict single-resource allowlist.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/casting/MediaStreamHandler.kt',
    layer: 'Byte-Range Streaming',
    summary: 'Parses RFC 7233 Range headers (206 Partial Content / 416) and streams ContentResolver files via a bounded 64 KB buffer.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/casting/DlnaController.kt',
    layer: 'AVTransport SOAP',
    summary: 'Executes SetAVTransportURI (with DIDL-Lite XML), Play, Pause, Stop, Seek, GetTransportInfo, GetProtocolInfo, and RenderingControl Volume/Mute.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/casting/CastManager.kt',
    layer: 'Session Engine',
    summary: 'Coordinates single active casting session, polls renderer state, records real casting history, and guarantees HTTP server cleanup on stop or disconnect.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/data/local/DataStoreManager.kt',
    layer: 'Persistence',
    summary: 'Persists verified Recent Devices, real Casting History sessions, and user Settings via Preferences DataStore with Reset App Data support.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/core/network/NetworkMonitor.kt',
    layer: 'Network Reliability',
    summary: 'Tracks WiFi, VPN, cellular fallback, and LAN IP changes via ConnectivityManager without requiring internet access.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/ui/screens/HomeScreen.kt',
    layer: 'Compose UI',
    summary: 'Clean Home dashboard with live connection state, System Photo Picker launchers, Recent Devices, and Casting History.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/ui/screens/ConnectDeviceScreen.kt',
    layer: 'Compose UI',
    summary: 'Connect Device screen with phone-to-TV illustration, single-select list, real scanning indicator, and clean empty/permission states.',
  },
  {
    path: 'app/src/main/java/com/shreecast/app/ui/screens/RemoteScreen.kt',
    layer: 'Compose UI',
    summary: 'TV Remote screen with live DLNA media/volume commands and disabled-with-explanation controls for unsupported keys.',
  },
];
