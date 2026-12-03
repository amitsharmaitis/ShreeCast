export type QrScanResult =
  | {
      kind: 'WIFI_CONFIG';
      ssid: string;
      security: 'WPA' | 'WEP' | 'nopass';
      password: string;
      hidden: boolean;
      raw: string;
    }
  | {
      kind: 'TV_PAIRING';
      ipAddress: string;
      port?: number;
      friendlyName?: string;
      udn?: string;
      manufacturer?: string;
      modelName?: string;
      descriptorUrl?: string;
      raw: string;
    }
  | {
      kind: 'INVALID';
      reason: string;
      raw: string;
    };

const IPV4_REGEX =
  /^(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(\.(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}$/;

function unescapeWifiField(value: string): string {
  let out = '';
  for (let i = 0; i < value.length; i += 1) {
    const ch = value[i];
    if (ch === '\\' && i + 1 < value.length) {
      out += value[i + 1];
      i += 1;
    } else {
      out += ch;
    }
  }
  return out;
}

function splitUnescapedSemicolons(input: string): string[] {
  const parts: string[] = [];
  let current = '';
  for (let i = 0; i < input.length; i += 1) {
    const ch = input[i];
    if (ch === '\\' && i + 1 < input.length) {
      current += ch + input[i + 1];
      i += 1;
    } else if (ch === ';') {
      if (current.length > 0) {
        parts.push(current);
        current = '';
      }
    } else {
      current += ch;
    }
  }
  if (current.length > 0) {
    parts.push(current);
  }
  return parts;
}

function parseWifiQr(raw: string): QrScanResult {
  const body = raw.slice(5); // strip "WIFI:"
  const tokens = splitUnescapedSemicolons(body);
  let ssid = '';
  let password = '';
  let security: 'WPA' | 'WEP' | 'nopass' = 'WPA';
  let hidden = false;

  for (const token of tokens) {
    const colonIdx = token.indexOf(':');
    if (colonIdx <= 0) continue;
    const key = token.slice(0, colonIdx).toUpperCase();
    const val = unescapeWifiField(token.slice(colonIdx + 1));
    switch (key) {
      case 'S':
        ssid = val.trim();
        break;
      case 'P':
        password = val;
        break;
      case 'T': {
        const upper = val.trim().toUpperCase();
        if (upper === 'WEP') security = 'WEP';
        else if (upper === 'NOPASS' || upper === 'NONE' || upper === '')
          security = 'nopass';
        else security = 'WPA';
        break;
      }
      case 'H':
        hidden = val.trim().toLowerCase() === 'true';
        break;
    }
  }

  if (!ssid) {
    return {
      kind: 'INVALID',
      reason: 'Wi-Fi QR code is missing a network name (SSID).',
      raw,
    };
  }

  return {
    kind: 'WIFI_CONFIG',
    ssid,
    security,
    password,
    hidden,
    raw,
  };
}

function parseValidPort(value: string | number | null | undefined): number | undefined {
  if (value === null || value === undefined || value === '') return undefined;
  const num = Number(value);
  if (!Number.isInteger(num) || num < 1 || num > 65535) return undefined;
  return num;
}

export function parseQrPayload(rawInput: string): QrScanResult {
  const raw = rawInput.trim();
  if (!raw) {
    return {
      kind: 'INVALID',
      reason: 'QR code is empty.',
      raw,
    };
  }

  if (raw.toUpperCase().startsWith('WIFI:')) {
    return parseWifiQr(raw);
  }

  // shreecast://pair?ip=192.168.1.50&port=1932&name=LG%20TV&udn=uuid:...
  if (raw.toLowerCase().startsWith('shreecast://')) {
    try {
      const normalized = raw.replace(/^shreecast:\/\//i, 'https://shreecast.local/');
      const url = new URL(normalized);
      const desc = url.searchParams.get('desc') ?? url.searchParams.get('descriptorUrl') ?? undefined;
      let ip = url.searchParams.get('ip')?.trim() ?? '';
      let port = parseValidPort(url.searchParams.get('port'));

      if (!ip && desc) {
        const descUrl = new URL(desc);
        ip = descUrl.hostname;
        port = port ?? parseValidPort(descUrl.port);
      }

      if (!IPV4_REGEX.test(ip)) {
        return {
          kind: 'INVALID',
          reason: 'ShreeCast pairing QR does not contain a valid TV IPv4 address.',
          raw,
        };
      }

      return {
        kind: 'TV_PAIRING',
        ipAddress: ip,
        port,
        friendlyName: url.searchParams.get('name')?.trim() || undefined,
        udn: url.searchParams.get('udn')?.trim() || undefined,
        manufacturer: url.searchParams.get('manufacturer')?.trim() || undefined,
        modelName: url.searchParams.get('model')?.trim() || undefined,
        descriptorUrl: desc,
        raw,
      };
    } catch {
      return {
        kind: 'INVALID',
        reason: 'Could not parse ShreeCast TV pairing URI.',
        raw,
      };
    }
  }

  // Direct UPnP descriptor URL: http://192.168.1.50:1932/MediaRenderer.xml
  if (/^https?:\/\//i.test(raw)) {
    try {
      const url = new URL(raw);
      if (!url.hostname) {
        return {
          kind: 'INVALID',
          reason: 'Descriptor URL is missing a host address.',
          raw,
        };
      }
      return {
        kind: 'TV_PAIRING',
        ipAddress: url.hostname,
        port: parseValidPort(url.port),
        descriptorUrl: raw,
        raw,
      };
    } catch {
      return {
        kind: 'INVALID',
        reason: 'Invalid TV descriptor URL in QR code.',
        raw,
      };
    }
  }

  // JSON payload: {"ip":"192.168.1.50","port":1932,"name":"LG webOS TV"}
  if (raw.startsWith('{') && raw.endsWith('}')) {
    try {
      const obj = JSON.parse(raw) as Record<string, unknown>;
      const desc =
        typeof obj.descriptorUrl === 'string'
          ? obj.descriptorUrl
          : typeof obj.desc === 'string'
            ? obj.desc
            : undefined;
      let ip = typeof obj.ip === 'string' ? obj.ip.trim() : typeof obj.ipAddress === 'string' ? obj.ipAddress.trim() : '';
      let port = parseValidPort(obj.port as string | number | undefined);
      if (!ip && desc) {
        const parsedDesc = new URL(desc);
        ip = parsedDesc.hostname;
        port = port ?? parseValidPort(parsedDesc.port);
      }
      if (!IPV4_REGEX.test(ip)) {
        return {
          kind: 'INVALID',
          reason: 'JSON TV pairing QR is missing a valid IPv4 address.',
          raw,
        };
      }
      return {
        kind: 'TV_PAIRING',
        ipAddress: ip,
        port,
        friendlyName:
          typeof obj.name === 'string'
            ? obj.name.trim() || undefined
            : typeof obj.friendlyName === 'string'
              ? obj.friendlyName.trim() || undefined
              : undefined,
        udn: typeof obj.udn === 'string' ? obj.udn.trim() || undefined : undefined,
        manufacturer:
          typeof obj.manufacturer === 'string'
            ? obj.manufacturer.trim() || undefined
            : undefined,
        modelName:
          typeof obj.modelName === 'string'
            ? obj.modelName.trim() || undefined
            : undefined,
        descriptorUrl: desc,
        raw,
      };
    } catch {
      return {
        kind: 'INVALID',
        reason: 'Malformed JSON in QR code.',
        raw,
      };
    }
  }

  // Bare IP[:port]
  const colonIdx = raw.lastIndexOf(':');
  if (colonIdx > 0) {
    const ipCandidate = raw.slice(0, colonIdx);
    const portCandidate = parseValidPort(raw.slice(colonIdx + 1));
    if (IPV4_REGEX.test(ipCandidate) && portCandidate !== undefined) {
      return {
        kind: 'TV_PAIRING',
        ipAddress: ipCandidate,
        port: portCandidate,
        raw,
      };
    }
  } else if (IPV4_REGEX.test(raw)) {
    return {
      kind: 'TV_PAIRING',
      ipAddress: raw,
      raw,
    };
  }

  return {
    kind: 'INVALID',
    reason:
      'Unsupported QR code. Scan a standard Wi-Fi QR (WIFI:...) or a TV pairing QR (shreecast://pair?... or descriptor URL).',
    raw,
  };
}
