
/** The cards a Smart Stack shows: its list parsed, without nested stacks or commands, and without cards turned off. */
export function parseWidgets(raw) {
  let list = [];
  if (Array.isArray(raw)) {
    list = raw;
  } else if (typeof raw === 'string') {
    const s = raw.trim();
    if (s.startsWith('[') && s.endsWith(']')) {
      try { list = JSON.parse(s); } catch (_) { list = s.split('\n'); }
    } else {
      list = s.split(/[\n,]+/).map((x) => x.trim()).filter(Boolean);
    }
  }

  if (!list || (list.length === 0 && !Array.isArray(raw))) {
    return [
      { type: 'clock', options: {}, enabled: true },
      { type: 'weather', options: {}, enabled: true },
      { type: 'media', options: {}, enabled: true }
    ];
  }

  const normalized = list.slice(0, 12).map((item, index) => {
    if (!item) return null;
    if (typeof item === 'object') {
      if (!item.type) return null;
      return {
        id: String(item.id || `card-${index}`),
        type: String(item.type).trim(),
        options: item.options || {},
        enabled: item.enabled !== false && item.active !== false
      };
    }
    const str = String(item).trim();
    if (str.startsWith('{') && str.endsWith('}')) {
      try {
        const obj = JSON.parse(str);
        if (obj.type) {
          return {
            id: String(obj.id || `card-${index}`),
            type: String(obj.type).trim(),
            options: obj.options || {},
            enabled: obj.enabled !== false && obj.active !== false
          };
        }
      } catch (_) {}
    }
    return { id: `card-${index}`, type: str, options: {}, enabled: true };
  }).filter((x) => x && x.type && !['stack', 'command'].includes(x.type));

  return normalized.filter((x) => x.enabled);
}

