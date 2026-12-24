// Satu-satunya pintu ke Worker.
export const API = 'https://api.cafeisekai.stream';
const TIMEOUT_MS = 30000;

// Hash berubah tiap foto diganti, jadi alamat ini boleh disimpan cache selamanya.
export const avatarUrl = (id, hash) => `${API}/v1/avatar/${id}/${hash}`;

export async function post(key, path, body, fetchFn = fetch) {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), TIMEOUT_MS);
  try {
    const res = await fetchFn(`${API}${path}`, {
      method: 'POST',
      headers: { authorization: `Bearer ${key}`, 'content-type': 'application/json' },
      body: JSON.stringify(body),
      signal: stop.signal,
    });
    const data = await res.json().catch(() => ({}));
    return { status: res.status, data };
  } catch (e) {
    if (e?.name === 'AbortError') throw new Error('Server terlalu lama menjawab');
    throw e;
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Memeriksa kunci Admin tanpa mengubah data: permintaan label kosong ditolak dengan 400
 * bila kuncinya benar, dan 401 bila salah.
 */
export async function checkKey(key, fetchFn = fetch) {
  const { status } = await post(key, '/v1/label', {}, fetchFn);
  if (status === 400) return true;
  if (status === 401) return false;
  throw new Error(`Server menjawab ${status}`);
}

export async function fetchSyncPage(rev, id, fetchFn = fetch) {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), TIMEOUT_MS);
  try {
    const res = await fetchFn(`${API}/v1/sync?rev=${rev}&id=${encodeURIComponent(id)}`, {
      headers: { 'cache-control': 'no-cache' },
      signal: stop.signal,
    });
    if (!res.ok) throw new Error(`Server menjawab ${res.status}`);
    return await res.json();
  } catch (e) {
    if (e?.name === 'AbortError') throw new Error('Server terlalu lama menjawab');
    throw e;
  } finally {
    clearTimeout(timer);
  }
}
